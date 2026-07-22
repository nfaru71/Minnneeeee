import pygame
import time
import random
from pyDatalog import pyDatalog
from src.minesweeper import MineSweeper

# =========================================================================
# Section 1: Define First-Order Logic Terms (FOL Terms)
# =========================================================================

pyDatalog.create_terms(
    'Adjacent, Revealed, Unknown, Flagged, '
    'SafeCondition, DangerCondition, Safe, Mine, '
    'R, C, R2, C2, N'
)

AGENT_UNKNOWN = -1
AGENT_FLAGGED = -2

# Dynamic facts asserted during the previous update. They are retracted before
# the next update so that the logical knowledge base always matches the board.
_dynamic_facts = []


# =========================================================================
# Section 2: Generation of Logical Facts and Rules
# =========================================================================

def init_static_facts(rows, cols):
    """Generate the eight-neighbour adjacency relation for the board."""
    global _dynamic_facts

    # A solver run starts with a clean logic database.
    pyDatalog.clear()
    _dynamic_facts = []

    for r in range(rows):
        for c in range(cols):
            for dr in (-1, 0, 1):
                for dc in (-1, 0, 1):
                    if dr == 0 and dc == 0:
                        continue
                    nr, nc = r + dr, c + dc
                    if 0 <= nr < rows and 0 <= nc < cols:
                        pyDatalog.assert_fact('Adjacent', r, c, nr, nc)


def init_rules():
    """Define the Safety and Danger inference rules."""
    # Safety rule:
    # If a revealed clue already has the required number of flagged neighbours,
    # each of its remaining unknown neighbours is safe.
    Safe(R2, C2) <= (
        SafeCondition(R, C)
        & Adjacent(R, C, R2, C2)
        & Unknown(R2, C2)
    )

    # Danger rule:
    # If all remaining unknown neighbours of a clue must contain the remaining
    # mines, each such unknown neighbour is a mine.
    Mine(R2, C2) <= (
        DangerCondition(R, C)
        & Adjacent(R, C, R2, C2)
        & Unknown(R2, C2)
    )


def _assert_dynamic(name, *values):
    """Assert a dynamic fact and remember it for the next update."""
    pyDatalog.assert_fact(name, *values)
    _dynamic_facts.append((name, values))


def update_knowledge_base(agent_board, rows, cols):
    """Replace dynamic facts with facts describing the current shadow board."""
    global _dynamic_facts

    for name, values in _dynamic_facts:
        pyDatalog.retract_fact(name, *values)
    _dynamic_facts = []

    # Basic state facts.
    for r in range(rows):
        for c in range(cols):
            value = agent_board[(r, c)]
            if value == AGENT_UNKNOWN:
                _assert_dynamic('Unknown', r, c)
            elif value == AGENT_FLAGGED:
                _assert_dynamic('Flagged', r, c)
            elif isinstance(value, int) and 0 <= value <= 8:
                _assert_dynamic('Revealed', r, c, value)

    # Conditions are computed from currently known FOL facts. Keeping these as
    # explicit facts avoids non-standard aggregate quantifiers in the rules.
    for r in range(rows):
        for c in range(cols):
            clue = agent_board[(r, c)]
            if not isinstance(clue, int) or not (0 <= clue <= 8):
                continue

            unknown_count = 0
            flagged_count = 0
            for dr in (-1, 0, 1):
                for dc in (-1, 0, 1):
                    if dr == 0 and dc == 0:
                        continue
                    nr, nc = r + dr, c + dc
                    if not (0 <= nr < rows and 0 <= nc < cols):
                        continue
                    state = agent_board[(nr, nc)]
                    if state == AGENT_UNKNOWN:
                        unknown_count += 1
                    elif state == AGENT_FLAGGED:
                        flagged_count += 1

            remaining_mines = clue - flagged_count
            if unknown_count > 0 and remaining_mines == 0:
                _assert_dynamic('SafeCondition', r, c)
            if unknown_count > 0 and remaining_mines == unknown_count:
                _assert_dynamic('DangerCondition', r, c)


def query_solver():
    """Query PyDatalog and return deduced safe cells and mine cells."""
    safe_answer = Safe(R, C)
    mine_answer = Mine(R, C)

    safe_moves = sorted({(int(r), int(c)) for r, c in safe_answer.data})
    mine_moves = sorted({(int(r), int(c)) for r, c in mine_answer.data})

    # In a consistent knowledge base the sets are disjoint. This defensive step
    # prevents an inconsistent cell from being revealed accidentally.
    mine_set = set(mine_moves)
    safe_moves = [cell for cell in safe_moves if cell not in mine_set]
    return safe_moves, mine_moves


# =========================================================================
# Section 3: Uncertainty Handling Strategy (Smart Guess) - Optional/Bonus
# =========================================================================

def get_safest_guess(agent_board, rows, cols, total_mines=None):
    """Choose an unknown cell with the lowest estimated local mine risk."""
    unknown_cells = [
        (r, c)
        for r in range(rows)
        for c in range(cols)
        if agent_board[(r, c)] == AGENT_UNKNOWN
    ]
    if not unknown_cells:
        return None

    risks = {}
    for r, c in unknown_cells:
        local_risks = []
        for dr in (-1, 0, 1):
            for dc in (-1, 0, 1):
                if dr == 0 and dc == 0:
                    continue
                cr, cc = r + dr, c + dc
                if not (0 <= cr < rows and 0 <= cc < cols):
                    continue

                clue = agent_board[(cr, cc)]
                if not isinstance(clue, int) or not (0 <= clue <= 8):
                    continue

                hidden = 0
                flagged = 0
                for ndr in (-1, 0, 1):
                    for ndc in (-1, 0, 1):
                        if ndr == 0 and ndc == 0:
                            continue
                        nr, nc = cr + ndr, cc + ndc
                        if not (0 <= nr < rows and 0 <= nc < cols):
                            continue
                        state = agent_board[(nr, nc)]
                        if state == AGENT_UNKNOWN:
                            hidden += 1
                        elif state == AGENT_FLAGGED:
                            flagged += 1

                if hidden > 0:
                    remaining = max(0, clue - flagged)
                    local_risks.append(min(1.0, remaining / hidden))

        if local_risks:
            # The strongest neighbouring constraint is the conservative estimate.
            risks[(r, c)] = max(local_risks)
        else:
            flagged_total = sum(
                1 for value in agent_board.values() if value == AGENT_FLAGGED
            )
            if total_mines is not None:
                remaining_total = max(0, total_mines - flagged_total)
                risks[(r, c)] = remaining_total / max(1, len(unknown_cells))
            else:
                risks[(r, c)] = 1.0

    minimum_risk = min(risks.values())
    candidates = [cell for cell, risk in risks.items() if risk == minimum_risk]
    return random.choice(candidates)


# =========================================================================
# Section 4: Main Agent Loop
# =========================================================================

def prolog_solver(game):
    init_static_facts(game.rows, game.cols)
    init_rules()

    agent_board = {
        (r, c): AGENT_UNKNOWN
        for r in range(game.rows)
        for c in range(game.cols)
    }

    start_r, start_c = game.get_start_pos()
    print(f"Starting at guaranteed safe position: {start_r}, {start_c}")

    # The environment reveals the centre while generating the board. reveal()
    # therefore returns None here; the documented value of that cell is zero.
    start_val = game.reveal(start_r, start_c)
    agent_board[(start_r, start_c)] = 0 if start_val is None else start_val

    running = True
    while running and not game.game_over:
        for event in pygame.event.get():
            if event.type == pygame.QUIT:
                running = False

        if not running:
            break

        update_knowledge_base(agent_board, game.rows, game.cols)
        safe_moves, mine_moves = query_solver()
        move_made = False

        # Flag deduced mines first. This allows subsequent safety deductions to
        # use all current flags during the next iteration.
        for r, c in mine_moves:
            if game.game_over:
                break
            if agent_board[(r, c)] == AGENT_UNKNOWN:
                game.flag(r, c)
                agent_board[(r, c)] = AGENT_FLAGGED
                move_made = True
                print(f"Deduced mine: ({r}, {c})")

        # Reveal every cell proved safe by the current knowledge base.
        for r, c in safe_moves:
            if game.game_over:
                break
            if agent_board[(r, c)] == AGENT_UNKNOWN:
                value = game.reveal(r, c)
                if value is not None:
                    agent_board[(r, c)] = value
                    move_made = True
                    print(f"Deduced safe: ({r}, {c}) = {value}")

        # If deterministic FOL rules cannot progress, use the bonus minimum-risk
        # heuristic. Guessing is unavoidable for some Minesweeper configurations.
        if not move_made and not game.game_over:
            print("Logical deadlock! Attempting safest guess...")
            guess = get_safest_guess(
                agent_board,
                game.rows,
                game.cols,
                getattr(game, '_total_mines', None)
            )
            if guess is None:
                print("No legal move remains.")
                break

            r, c = guess
            value = game.reveal(r, c)
            if value is not None:
                agent_board[(r, c)] = value
                print(f"Guessed: ({r}, {c}) = {value}")

        game.render()
        time.sleep(0.2)

    if game.game_over:
        print("Solver finished:", "VICTORY" if game.victory else "DEFEAT")

    while running:
        for event in pygame.event.get():
            if event.type == pygame.QUIT:
                running = False
        game.render()
        time.sleep(0.02)

    pygame.quit()


if __name__ == "__main__":
    ms = MineSweeper(
        rows=9,
        cols=9,
        mines=10,
        seed=99,
        auto_flood_fill=False
    )
    prolog_solver(ms)

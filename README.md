# Minesweeper Solver with First-Order Logic

## Project Overview
Intelligent Minesweeper agent that uses first-order logic (FOL) and an inference engine to solve the classic puzzle. It implements logical deduction rules to identify safe cells and mines.

## Implementation
1. FOL representation of board state and adjacency
2. PyDatalog inference engine
3. Safety and Danger rules
4. Iterative query, action, and knowledge-base update loop
5. Minimum-risk heuristic for unavoidable logical deadlocks

## Requirements
- Python 3
- pygame
- pyDatalog

Install dependencies:

    pip install -r requirements.txt

Run the intelligent solver:

    python main.py

Run the manual game:

    python manual.py

The default evaluation scenario is a 9x9 board with 10 mines, seed 99, and auto_flood_fill disabled.

package com.alleyverse;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.content.Intent;
import android.net.Uri;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.*;
import android.opengl.GLSurfaceView;
import java.net.*;
import java.io.*;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.CopyOnWriteArrayList;

public class MainActivity extends Activity {
    private final String playerId = UUID.randomUUID().toString().substring(0, 6);
    private final ExecutorService network = Executors.newCachedThreadPool();
    private final CopyOnWriteArrayList<PrintWriter> peers = new CopyOnWriteArrayList<>();
    private ServerSocket server;
    private Socket socket;
    private BufferedWriter writer;
    private VoxelRenderer renderer;
    private TextView status, chatLog;
    private EditText ipInput;
    private FrameLayout root;
    private float joyX, joyY, lastLookX, lastLookY;
    private boolean looking;
    private static final int PICK_PHOTO=4102;
    private long lastSend;
    private float yaw;
    private final HandlerTick tick = new HandlerTick();

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().getDecorView().setSystemUiVisibility(5894 | 1024 | 512);
        showMenu();
    }

    private void choosePhoto() {
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        startActivityForResult(intent,PICK_PHOTO);
    }

    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data) {
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode!=PICK_PHOTO || resultCode!=RESULT_OK || data==null || data.getData()==null)return;
        Uri uri=data.getData();
        try { getContentResolver().takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch(Exception ignored) {}
        getSharedPreferences("alleyverse_world",MODE_PRIVATE).edit().putString("photo_uri",uri.toString()).apply();
        loadPhoto(uri);
    }

    private void loadPhoto(Uri uri) {
        network.execute(() -> {
            try {
                BitmapFactory.Options bounds=new BitmapFactory.Options(); bounds.inJustDecodeBounds=true;
                try(InputStream in=getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(in,null,bounds);}
                int sample=1; while(bounds.outWidth/sample>1024 || bounds.outHeight/sample>1024) sample*=2;
                BitmapFactory.Options opts=new BitmapFactory.Options(); opts.inSampleSize=sample;
                Bitmap bitmap;
                try(InputStream in=getContentResolver().openInputStream(uri)){bitmap=BitmapFactory.decodeStream(in,null,opts);}
                if(bitmap==null)throw new IOException("تصویر قابل خواندن نیست");
                runOnUiThread(() -> {
                    if(renderer!=null){renderer.setPhotoBitmap(bitmap);Toast.makeText(this,"عکس روی دیوار محله قرار گرفت",Toast.LENGTH_LONG).show();}
                    else bitmap.recycle();
                });
            } catch(Exception e) {
                runOnUiThread(() -> Toast.makeText(this,"خطا در خواندن عکس: "+e.getMessage(),Toast.LENGTH_LONG).show());
            }
        });
    }

    private void showMenu() {
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER);
        page.setPadding(28, 24, 28, 24);
        page.setBackgroundColor(Color.rgb(18, 29, 39));
        TextView title = new TextView(this);
        title.setText("ALLEYVERSE");
        title.setTextColor(Color.WHITE);
        title.setTextSize(34);
        title.setGravity(Gravity.CENTER);
        title.setTypeface(null, 1);
        page.addView(title);
        TextView sub = new TextView(this);
        sub.setText("دنیای مکعبی • گشت‌وگذار اول‌شخص • بازی محلی");
        sub.setTextColor(0xffcbd5df);
        sub.setGravity(Gravity.CENTER);
        sub.setTextSize(15);
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-1, -2);
        sp.topMargin = 10;
        page.addView(sub, sp);
        status = new TextView(this);
        status.setText("برای بازی تک‌نفره، ورود به دنیا را بزن.");
        status.setTextColor(Color.WHITE);
        status.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams st = new LinearLayout.LayoutParams(-1, -2);
        st.topMargin = 24;
        page.addView(status, st);
        Button solo = new Button(this);
        solo.setText("ورود به دنیا");
        page.addView(solo, spaced());
        solo.setOnClickListener(v -> startGame());
        Button host = new Button(this);
        host.setText("ساخت بازی محلی (میزبان)");
        page.addView(host, spaced());
        host.setOnClickListener(v -> { startHost(); startGame(); });
        ipInput = new EditText(this);
        ipInput.setSingleLine(true);
        ipInput.setHint("IP گوشی میزبان");
        ipInput.setTextColor(Color.WHITE);
        ipInput.setHintTextColor(0xffaaaaaa);
        ipInput.setInputType( android.text.InputType.TYPE_CLASS_TEXT);
        page.addView(ipInput, spaced());
        Button join = new Button(this);
        join.setText("پیوستن به بازی محلی");
        page.addView(join);
        join.setOnClickListener(v -> {
            String address = ipInput.getText().toString().trim();
            if (address.isEmpty()) { status.setText("IP میزبان را وارد کن."); return; }
            connect(address);
            startGame();
        });
        TextView note = new TextView(this);
        note.setText("برای چندنفره، هر دو گوشی روی یک Wi-Fi یا هات‌اسپات باشند. پورت 8888");
        note.setTextColor(0xffaebdca);
        note.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams np = spaced();
        page.addView(note, np);
        setContentView(page);
    }

    private LinearLayout.LayoutParams spaced() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = 12;
        return p;
    }

    private void startGame() {
        root = new FrameLayout(this);
        renderer = new VoxelRenderer();
        GLSurfaceView gl = new GLSurfaceView(this);
        gl.setEGLContextClientVersion(2);
        gl.setRenderer(renderer);
        gl.setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
        root.addView(gl);
        TextView cross = new TextView(this);
        cross.setText("+");
        cross.setTextColor(Color.WHITE);
        cross.setTextSize(30);
        cross.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams crossP = new FrameLayout.LayoutParams(60, 60, Gravity.CENTER);
        root.addView(cross, crossP);

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.setGravity(Gravity.CENTER);
        left.setBackgroundColor(0x55334455);
        TextView pad = new TextView(this);
        pad.setText("◀     ▲\n\n▼     ▶");
        pad.setTextColor(Color.WHITE);
        pad.setTextSize(24);
        pad.setGravity(Gravity.CENTER);
        left.addView(pad, new LinearLayout.LayoutParams(170, 140));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(190, 160, Gravity.BOTTOM | Gravity.LEFT);
        lp.setMargins(18, 0, 0, 18);
        root.addView(left, lp);
        pad.setOnTouchListener((v,e) -> {
            float x=(e.getX()/v.getWidth()-.5f)*2f;
            float y=(e.getY()/v.getHeight()-.5f)*2f;
            if(e.getAction()==MotionEvent.ACTION_UP || e.getAction()==MotionEvent.ACTION_CANCEL) { joyX=joyY=0; }
            else { joyX=Math.max(-1,Math.min(1,x)); joyY=Math.max(-1,Math.min(1,y)); }
            return true;
        });

        View look = new View(this);
        FrameLayout.LayoutParams lookP = new FrameLayout.LayoutParams(-1, -1);
        look.setOnTouchListener((v,e) -> {
            if(e.getX() < v.getWidth()*.42f) return false;
            if(e.getAction()==MotionEvent.ACTION_DOWN) { looking=true; lastLookX=e.getX(); lastLookY=e.getY(); return true; }
            if(e.getAction()==MotionEvent.ACTION_MOVE && looking) {
                float dx=e.getX()-lastLookX;
                float dy=e.getY()-lastLookY;
                lastLookX=e.getX(); lastLookY=e.getY();
                yaw += dx*.006f;
                renderer.setYaw(yaw);
                renderer.addPitch(-dy*.0045f);
                return true;
            }
            if(e.getAction()==MotionEvent.ACTION_UP || e.getAction()==MotionEvent.ACTION_CANCEL) { looking=false; return true; }
            return looking;
        });
        root.addView(look, lookP);
        // Keep the movement pad above the look surface.
        root.removeView(left); root.addView(left, lp);

        Button paint = hudButton("🎨", Gravity.RIGHT | Gravity.BOTTOM, 18, 18, 76, 64);
        paint.setTextSize(24);
        paint.setOnClickListener(v -> { renderer.firePaint(); float[] p=renderer.getPosition(); sendLine("B|"+playerId+"|"+p[0]+"|"+p[1]+"|"+yaw); });
        Button chat = hudButton("چت", Gravity.RIGHT | Gravity.BOTTOM, 105, 18, 76, 64);
        chat.setOnClickListener(v -> openChat());
        Button build = hudButton("ساخت", Gravity.RIGHT | Gravity.BOTTOM, 192, 18, 76, 64);
        build.setOnClickListener(v -> {
            boolean enabled=!renderer.isBuildMode();
            renderer.setBuildMode(enabled);
            Toast.makeText(this, enabled ? "حالت ساخت فعال شد" : "حالت ساخت خاموش شد", Toast.LENGTH_SHORT).show();
        });
        Button place = hudButton("+", Gravity.RIGHT | Gravity.BOTTOM, 279, 18, 64, 64);
        place.setTextSize(25);
        place.setOnClickListener(v -> {
            if(renderer.isBuildMode()) {
                float[] b=renderer.placeBlock();
                sendLine("A|"+playerId+"|"+b[0]+"|"+b[1]+"|"+b[2]+"|"+b[3]+"|"+b[4]+"|"+b[5]);
                saveWorld();
            } else Toast.makeText(this,"اول حالت ساخت را فعال کن",Toast.LENGTH_SHORT).show();
        });
        Button remove = hudButton("−", Gravity.RIGHT | Gravity.BOTTOM, 352, 18, 64, 64);
        remove.setTextSize(25);
        remove.setOnClickListener(v -> {
            if(renderer.isBuildMode()) {
                float[] b=renderer.removeBlock();
                if(b!=null) sendLine("R|"+playerId+"|"+b[0]+"|"+b[1]+"|"+b[2]);
                saveWorld();
            }
        });
        Button photo = hudButton("عکس", Gravity.RIGHT | Gravity.BOTTOM, 425, 18, 68, 64);
        photo.setTextSize(13);
        photo.setOnClickListener(v -> choosePhoto());
        Button save = hudButton("ذخیره", Gravity.RIGHT | Gravity.BOTTOM, 498, 18, 68, 64);
        save.setTextSize(13);
        save.setOnClickListener(v -> { saveWorld(); Toast.makeText(this,"محله ذخیره شد",Toast.LENGTH_SHORT).show(); });
        Button jump = hudButton("پرش", Gravity.RIGHT | Gravity.BOTTOM, 644, 18, 68, 64);
        jump.setTextSize(13);
        jump.setOnClickListener(v -> renderer.jump());
        Button material = hudButton("جنس", Gravity.RIGHT | Gravity.BOTTOM, 571, 18, 68, 64);
        material.setTextSize(13);
        material.setOnClickListener(v -> Toast.makeText(this,"جنس بلوک: "+renderer.cycleMaterial(),Toast.LENGTH_SHORT).show());
        status = new TextView(this);
        status.setText("ALLEYVERSE  •  تک‌نفره");
        status.setTextColor(Color.WHITE);
        status.setTextSize(13);
        status.setPadding(12, 8, 12, 8);
        status.setBackgroundColor(0x77000000);
        FrameLayout.LayoutParams statusP = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.LEFT);
        root.addView(status, statusP);
        setContentView(root);
        String saved=getSharedPreferences("alleyverse_world",MODE_PRIVATE).getString("blocks","");
        renderer.loadBlocks(saved);
        String photoUri=getSharedPreferences("alleyverse_world",MODE_PRIVATE).getString("photo_uri",null);
        if(photoUri!=null) loadPhoto(Uri.parse(photoUri));
        tick.start();
    }

    private void saveWorld() {
        if(renderer!=null) getSharedPreferences("alleyverse_world",MODE_PRIVATE).edit().putString("blocks",renderer.saveBlocks()).apply();
    }

    private Button hudButton(String label, int gravity, int right, int bottom, int w, int h) {
        Button b = new Button(this);
        b.setText(label);
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(w,h,gravity);
        p.setMargins(0,0,right,bottom);
        root.addView(b,p);
        return b;
    }

    private void openChat() {
        EditText input = new EditText(this);
        input.setHint("پیامت را بنویس...");
        new android.app.AlertDialog.Builder(this)
            .setTitle("چت AlleyVerse")
            .setView(input)
            .setNegativeButton("بستن", null)
            .setPositiveButton("ارسال", (d,w) -> {
                String message=input.getText().toString().trim();
                if(!message.isEmpty()) sendLine("C|" + playerId + "|" + clean(message));
                Toast.makeText(this, "پیام ارسال شد", Toast.LENGTH_SHORT).show();
            }).show();
    }

    private String clean(String s) { return s.replace("|"," ").replace("\n"," ").replace("\r"," "); }

    private String getLocalIp() {
        try {
            java.util.Enumeration<java.net.NetworkInterface> interfaces = java.net.NetworkInterface.getNetworkInterfaces();
            while (interfaces.hasMoreElements()) {
                java.net.NetworkInterface ni = interfaces.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                java.util.Enumeration<java.net.InetAddress> addresses = ni.getInetAddresses();
                while (addresses.hasMoreElements()) {
                    java.net.InetAddress address = addresses.nextElement();
                    if (address instanceof java.net.Inet4Address && !address.isLoopbackAddress() && !address.isLinkLocalAddress()) {
                        return address.getHostAddress();
                    }
                }
            }
        } catch (Exception ignored) {}
        return "IP در دسترس نیست";
    }

    private void startHost() {
        network.execute(() -> {
            try {
                server = new ServerSocket(8888);
                runOnUiThread(() -> { if(status!=null) status.setText("میزبان LAN فعال • IP: "+getLocalIp()+" • پورت 8888"); });
                while(!isFinishing()) {
                    Socket s=server.accept();
                    PrintWriter out=new PrintWriter(new OutputStreamWriter(s.getOutputStream(),"UTF-8"),true);
                    peers.add(out);
                    sendWorldSnapshot(out);
                    network.execute(() -> readSocket(s, out));
                }
            } catch(Exception e) {
                runOnUiThread(() -> { if(status!=null) status.setText("خطای میزبان: "+e.getMessage()); });
            }
        });
    }

    private void sendWorldSnapshot(PrintWriter out) {
        VoxelRenderer current=renderer;
        if(current==null || out==null)return;
        // The regular 100 ms position broadcast sends the real host player.
        // Do not create a fake HOST avatar on every joining client.
        String saved=current.saveBlocks();
        if(!saved.isEmpty()) for(String row:saved.split(";")) {
            String[] v=row.split(",");
            if(v.length==6) out.println("A|HOST|"+String.join("|",v));
        }
    }

    private void connect(String address) {
        network.execute(() -> {
            try {
                Socket s=new Socket();
                s.connect(new InetSocketAddress(address,8888),6000);
                socket=s;
                writer=new BufferedWriter(new OutputStreamWriter(s.getOutputStream(),"UTF-8"));
                runOnUiThread(() -> { if(status!=null) status.setText("متصل به میزبان: "+address); });
                readSocket(s, null);
            } catch(Exception e) {
                runOnUiThread(() -> Toast.makeText(this,"اتصال ناموفق: "+e.getMessage(),Toast.LENGTH_LONG).show());
            }
        });
    }

    private void readSocket(Socket s, PrintWriter hostPeer) {
        try {
            BufferedReader in=new BufferedReader(new InputStreamReader(s.getInputStream(),"UTF-8"));
            String line;
            while((line=in.readLine())!=null) {
                String msg=line;
                runOnUiThread(() -> receiveLine(msg));
                if(hostPeer!=null) {
                    for(PrintWriter p:peers) if(p!=null && p!=hostPeer) p.println(msg);
                }
            }
        } catch(Exception ignored) {}
        finally {
            if(hostPeer!=null) peers.remove(hostPeer);
            try{s.close();}catch(Exception ignored){}
        }
    }

    private synchronized void sendLine(String line) {
        try {
            if(writer!=null) { writer.write(line); writer.newLine(); writer.flush(); }
            else for(PrintWriter p:peers) p.println(line);
        } catch(Exception ignored) {}
    }

    private void showChatBubble(String sender, String message) {
        if (root == null) return;
        TextView bubble = new TextView(this);
        bubble.setText(sender + "  •  " + message);
        bubble.setTextColor(Color.WHITE);
        bubble.setTextSize(15);
        bubble.setPadding(22, 14, 22, 14);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xdd182635);
        bg.setCornerRadius(28f);
        bg.setStroke(2, 0xff70c8d8);
        bubble.setBackground(bg);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        params.topMargin = 54;
        root.addView(bubble, params);
        bubble.bringToFront();
        root.postDelayed(() -> { if (root != null) root.removeView(bubble); }, 4000);
    }

    private void receiveLine(String line) {
        if(renderer==null) return;
        try {
            String[] p=line.split("\\|",6);
            if(p[0].equals("P") && p.length>=5 && !p[1].equals(playerId)) renderer.setRemote(p[1],Float.parseFloat(p[2]),Float.parseFloat(p[3]),Float.parseFloat(p[4]));
            else if(p[0].equals("C") && p.length>=3 && !p[1].equals(playerId)) showChatBubble(p[1],p[2]);
            else if(p[0].equals("B") && p.length>=5 && !p[1].equals(playerId)) renderer.fireRemotePaint(Float.parseFloat(p[2]),Float.parseFloat(p[3]),Float.parseFloat(p[4]));
            else if(p[0].equals("A") && p.length>=8 && !p[1].equals(playerId)) {
                renderer.addRemoteBlock(new float[]{Float.parseFloat(p[2]),Float.parseFloat(p[3]),Float.parseFloat(p[4]),Float.parseFloat(p[5]),Float.parseFloat(p[6]),Float.parseFloat(p[7])});
                saveWorld();
            }
            else if(p[0].equals("R") && p.length>=4 && !p[1].equals(playerId)) {
                if(p.length>=5) renderer.removeRemoteBlock(Float.parseFloat(p[2]),Float.parseFloat(p[3]),Float.parseFloat(p[4]));
                else renderer.removeRemoteBlock(Float.parseFloat(p[2]),Float.NaN,Float.parseFloat(p[3]));
                saveWorld();
            }
        } catch(Exception ignored) {}
    }

    private class HandlerTick implements Runnable {
        private boolean running;
        void start(){ running=true; root.post(this); }
        public void run(){
            if(!running || renderer==null) return;
            renderer.move(joyX,joyY);
            long now=System.currentTimeMillis();
            if(now-lastSend>100){
                float[] pos=renderer.getPosition();
                sendLine("P|"+playerId+"|"+pos[0]+"|"+pos[1]+"|"+yaw);
                lastSend=now;
            }
            root.postDelayed(this,33);
        }
        void stop(){running=false;}
    }

    @Override protected void onDestroy() {
        tick.stop();
        try { if(socket!=null) socket.close(); if(server!=null) server.close(); } catch(Exception ignored) {}
        network.shutdownNow();
        super.onDestroy();
    }
}

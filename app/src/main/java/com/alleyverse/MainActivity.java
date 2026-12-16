package com.alleyverse;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.view.MotionEvent;
import android.widget.*;
import java.io.*;
import java.net.*;
import java.util.concurrent.*;
import android.opengl.GLSurfaceView;

public class MainActivity extends Activity {
    private ExecutorService net = Executors.newSingleThreadExecutor();
    private ServerSocket server;
    private Socket socket;
    private TextView status;
    private EditText ip;
    private volatile float moveX=0, moveY=0, lookX=0, lookY=0;
    private GameView game;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().getDecorView().setSystemUiVisibility(5894|1024|512);
        FrameLayout root = new FrameLayout(this);
        game = new GameView(this);
        root.addView(game);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(18,18,18,18);
        panel.setBackgroundColor(0x990e1724);
        TextView title = new TextView(this); title.setText("ALLEYVERSE  •  LAN"); title.setTextColor(Color.WHITE); title.setTextSize(18); title.setGravity(Gravity.CENTER);
        panel.addView(title);
        status = new TextView(this); status.setText("برای بازی، میزبان یا اتصال را انتخاب کن"); status.setTextColor(Color.WHITE); panel.addView(status);
        LinearLayout actions = new LinearLayout(this);
        Button host = new Button(this); host.setText("میزبان شو");
        Button join = new Button(this); join.setText("اتصال");
        ip = new EditText(this); ip.setSingleLine(true); ip.setHint("IP میزبان"); ip.setTextColor(Color.WHITE); ip.setHintTextColor(0xffcccccc); ip.setInputType( android.text.InputType.TYPE_CLASS_TEXT);
        actions.addView(host); actions.addView(join); panel.addView(actions); panel.addView(ip);
        host.setOnClickListener(v -> startHost());
        join.setOnClickListener(v -> joinHost());
        FrameLayout.LayoutParams pp = new FrameLayout.LayoutParams(520, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        root.addView(panel,pp);
        TextView controls = new TextView(this); controls.setText("◀     ▲     ▶     ▼                         لمس سمت راست برای چرخش"); controls.setTextColor(Color.WHITE); controls.setTextSize(18); controls.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams cp = new FrameLayout.LayoutParams(-1,150,Gravity.BOTTOM);
        root.addView(controls,cp);
        controls.setOnTouchListener((v,e)->{ if(e.getAction()==MotionEvent.ACTION_DOWN || e.getAction()==MotionEvent.ACTION_MOVE){ float x=e.getX()/v.getWidth(); moveX=x<.25f?-1:x<.5f?0:x<.75f?1:0; moveY=x>=.25f&&x<.5f?1:x>=.75f?-1:0; } if(e.getAction()==MotionEvent.ACTION_UP){moveX=moveY=0;} return true;});
        root.setOnTouchListener((v,e)->{ if(e.getX()>v.getWidth()*.55f && e.getAction()==MotionEvent.ACTION_MOVE){lookX+=e.getX()-e.getHistoricalX(0); lookY+=e.getY()-e.getHistoricalY(0);} return true;});
        setContentView(root);
    }

    private void startHost() {
        status.setText("در حال راه‌اندازی میزبان روی پورت 8888…");
        net.execute(()->{ try {
            server=new ServerSocket(8888);
            String local="IP گوشی را از تنظیمات Wi‑Fi ببینید";
            runOnUiThread(()->status.setText("میزبان فعال است • پورت 8888\\n"+local+"\\nگوشی مهمان باید به همین Wi-Fi/هات‌اسپات وصل باشد."));
            while(!isFinishing()){ Socket s=server.accept(); socket=s; runOnUiThread(()->status.setText("یک بازیکن متصل شد: "+s.getInetAddress().getHostAddress())); }
        } catch(Exception ex){runOnUiThread(()->status.setText("خطای میزبان: "+ex.getMessage()));}});
    }
    private void joinHost() {
        String address=ip.getText().toString().trim();
        status.setText("در حال اتصال…");
        net.execute(()->{try{ Socket s=new Socket(); s.connect(new InetSocketAddress(address,8888),5000); socket=s; runOnUiThread(()->status.setText("به میزبان متصل شدی!")); }catch(Exception e){runOnUiThread(()->status.setText("اتصال ناموفق: "+e.getMessage()));}});
    }
    @Override protected void onDestroy(){super.onDestroy();try{if(socket!=null)socket.close();if(server!=null)server.close();}catch(Exception ignored){}net.shutdownNow();}

    class GameView extends GLSurfaceView {
        GameView(Activity a){super(a);setEGLContextClientVersion(2);setRenderer(new VoxelRenderer());setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);}
    }
}

package com.alleyverse;

import android.opengl.GLES20;
import android.graphics.Bitmap;
import android.opengl.GLUtils;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import java.nio.*;
import java.util.concurrent.ConcurrentHashMap;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class VoxelRenderer implements GLSurfaceView.Renderer {
    private static final String VERTEX =
        "attribute vec3 aPos; attribute vec3 aColor; uniform mat4 uMVP; varying vec3 vColor; " +
        "void main(){ gl_Position=uMVP*vec4(aPos,1.0); vColor=aColor; }";
    private static final String FRAGMENT =
        "precision mediump float; varying vec3 vColor; void main(){ gl_FragColor=vec4(vColor,1.0); }";
    private int program, posLoc, colorLoc, mvpLoc;
    private int photoProgram, photoTexture=-1;
    private volatile Bitmap pendingPhoto;
    private FloatBuffer photoBuffer;
    private static final String PHOTO_VERTEX =
        "attribute vec3 aPos; attribute vec2 aUv; uniform mat4 uMVP; varying vec2 vUv; " +
        "void main(){ gl_Position=uMVP*vec4(aPos,1.0); vUv=aUv; }";
    private static final String PHOTO_FRAGMENT =
        "precision mediump float; varying vec2 vUv; uniform sampler2D uTexture; " +
        "void main(){ gl_FragColor=texture2D(uTexture,vUv); }";
    private FloatBuffer worldBuffer;
    private int worldCount;
    private final float[] projection=new float[16], view=new float[16], vp=new float[16], model=new float[16], mvp=new float[16];
    private volatile float x=0, z=7, yaw=0, pitch=0;
    private volatile float playerY=0f, verticalVelocity=0f;
    private volatile boolean grounded=true;
    private FloatBuffer texturedCube;
    private final ConcurrentHashMap<String,float[]> remote=new ConcurrentHashMap<>();
    private volatile int paintFlash=0;
    private volatile float paintX, paintZ;
    private final java.util.List<float[]> projectiles = new java.util.concurrent.CopyOnWriteArrayList<>();
    private final java.util.List<float[]> placedBlocks = new java.util.concurrent.CopyOnWriteArrayList<>();
    private volatile boolean buildMode = false;
    private volatile int selectedMaterial=0;
    private static final float[][] MATERIALS={
        {0.72f,0.48f,0.30f},{0.28f,0.62f,0.30f},{0.48f,0.50f,0.54f},
        {0.70f,0.70f,0.66f},{0.25f,0.48f,0.76f},{0.48f,0.28f,0.16f},
        {0.80f,0.72f,0.32f},{0.18f,0.68f,0.68f}
    };
    private static final String[] MATERIAL_NAMES={"آجر","چمن","سنگ","سیمان","آبی","چوب","شن","فیروزه‌ای"};

    @Override public void onSurfaceCreated(GL10 gl,EGLConfig config) {
        GLES20.glClearColor(0.52f,0.75f,0.91f,1f);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        GLES20.glEnable(GLES20.GL_CULL_FACE);
        int vs=compile(GLES20.GL_VERTEX_SHADER,VERTEX), fs=compile(GLES20.GL_FRAGMENT_SHADER,FRAGMENT);
        program=GLES20.glCreateProgram();
        GLES20.glAttachShader(program,vs); GLES20.glAttachShader(program,fs); GLES20.glLinkProgram(program);
        posLoc=GLES20.glGetAttribLocation(program,"aPos");
        colorLoc=GLES20.glGetAttribLocation(program,"aColor");
        mvpLoc=GLES20.glGetUniformLocation(program,"uMVP");
        int pvs=compile(GLES20.GL_VERTEX_SHADER,PHOTO_VERTEX), pfs=compile(GLES20.GL_FRAGMENT_SHADER,PHOTO_FRAGMENT);
        photoProgram=GLES20.glCreateProgram();
        GLES20.glAttachShader(photoProgram,pvs); GLES20.glAttachShader(photoProgram,pfs); GLES20.glLinkProgram(photoProgram);
        photoBuffer=photoQuad();
        texturedCube=makeTexturedCube();
        buildWorld();
    }

    private int compile(int type,String source) {
        int shader=GLES20.glCreateShader(type);
        GLES20.glShaderSource(shader,source); GLES20.glCompileShader(shader);
        return shader;
    }

    @Override public void onSurfaceChanged(GL10 gl,int width,int height) {
        GLES20.glViewport(0,0,width,height);
        float ratio=(float)width/Math.max(1,height);
        Matrix.perspectiveM(projection,0,70f,ratio,0.1f,100f);
    }

    @Override public void onDrawFrame(GL10 gl) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT|GLES20.GL_DEPTH_BUFFER_BIT);
        GLES20.glUseProgram(program);
        Bitmap photo=pendingPhoto;
        if(photo!=null) {
            pendingPhoto=null;
            if(photoTexture!=-1) GLES20.glDeleteTextures(1,new int[]{photoTexture},0);
            int[] ids=new int[1]; GLES20.glGenTextures(1,ids,0); photoTexture=ids[0];
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,photoTexture);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MIN_FILTER,GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_MAG_FILTER,GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_S,GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D,GLES20.GL_TEXTURE_WRAP_T,GLES20.GL_CLAMP_TO_EDGE);
            GLUtils.texImage2D(GLES20.GL_TEXTURE_2D,0,photo,0);
            photo.recycle();
        }
        float dx=(float)(Math.sin(yaw)*Math.cos(pitch));
        float dz=(float)(-Math.cos(yaw)*Math.cos(pitch));
        float dy=(float)Math.sin(pitch);
        Matrix.setLookAtM(view,0,x,1.62f+playerY,z,x+dx,1.62f+playerY+dy,z+dz,0,1,0);
        Matrix.multiplyMM(vp,0,projection,0,view,0);
        draw(worldBuffer,worldCount,identity());
        if(photoTexture!=-1) drawPhoto();
        for(float[] p:remote.values()) {
            float[] transform=identity();
            Matrix.translateM(transform,0,p[0],0.65f,p[1]);
            Matrix.rotateM(transform,0,p[2],0,1,0);
            Matrix.scaleM(transform,0,0.55f,1.3f,0.55f);
            draw(cubeBuffer(0.15f,0.65f,0.95f),36,transform);
        }
        for (float[] shot : projectiles) {
            float[] t=identity(); Matrix.translateM(t,0,shot[0],shot[1],shot[2]);
            Matrix.scaleM(t,0,0.13f,0.13f,0.13f);
            draw(cubeBuffer(1f,0.12f,0.42f),36,t);
            shot[0]+=shot[3]; shot[1]+=shot[4]; shot[2]+=shot[5]; shot[6]--;
        }
        projectiles.removeIf(p -> p[6] <= 0 || Math.abs(p[0]-x)>30 || Math.abs(p[2]-z)>30);
        for (float[] block : placedBlocks) {
            float[] t=identity(); Matrix.translateM(t,0,block[0],block[1],block[2]);
            if(photoTexture!=-1) drawTexturedCube(t);
            else draw(cubeBuffer(block[3],block[4],block[5]),36,t);
        }
        if(paintFlash>0) {
            float[] t=identity();
            Matrix.translateM(t,0,paintX,1.45f,paintZ);
            Matrix.scaleM(t,0,0.24f,0.24f,0.24f);
            draw(cubeBuffer(1f,0.25f,0.65f),36,t);
            paintFlash--;
        }
    }

    private float[] identity(){float[] m=new float[16];Matrix.setIdentityM(m,0);return m;}

    private FloatBuffer photoQuad() {
        // A wall-mounted photo panel on the left-hand building facade.
        float[] v={-4.02f,0.65f,0.5f,0f,1f, -4.02f,0.65f,-2.5f,1f,1f,
                   -4.02f,2.95f,-2.5f,1f,0f, -4.02f,0.65f,0.5f,0f,1f,
                   -4.02f,2.95f,-2.5f,1f,0f, -4.02f,2.95f,0.5f,0f,0f};
        ByteBuffer bb=ByteBuffer.allocateDirect(v.length*4).order(ByteOrder.nativeOrder());
        FloatBuffer fb=bb.asFloatBuffer(); fb.put(v).position(0); return fb;
    }
    private FloatBuffer makeTexturedCube() {
        float[] p={
        -0.5f,-0.5f,0.5f,0,1, 0.5f,-0.5f,0.5f,1,1, 0.5f,0.5f,0.5f,1,0, -0.5f,-0.5f,0.5f,0,1, 0.5f,0.5f,0.5f,1,0, -0.5f,0.5f,0.5f,0,0,
        0.5f,-0.5f,-0.5f,0,1, -0.5f,-0.5f,-0.5f,1,1, -0.5f,0.5f,-0.5f,1,0, 0.5f,-0.5f,-0.5f,0,1, -0.5f,0.5f,-0.5f,1,0, 0.5f,0.5f,-0.5f,0,0,
        -0.5f,-0.5f,-0.5f,0,1, -0.5f,-0.5f,0.5f,1,1, -0.5f,0.5f,0.5f,1,0, -0.5f,-0.5f,-0.5f,0,1, -0.5f,0.5f,0.5f,1,0, -0.5f,0.5f,-0.5f,0,0,
        0.5f,-0.5f,0.5f,0,1, 0.5f,-0.5f,-0.5f,1,1, 0.5f,0.5f,-0.5f,1,0, 0.5f,-0.5f,0.5f,0,1, 0.5f,0.5f,-0.5f,1,0, 0.5f,0.5f,0.5f,0,0,
        -0.5f,0.5f,0.5f,0,1, 0.5f,0.5f,0.5f,1,1, 0.5f,0.5f,-0.5f,1,0, -0.5f,0.5f,0.5f,0,1, 0.5f,0.5f,-0.5f,1,0, -0.5f,0.5f,-0.5f,0,0,
        -0.5f,-0.5f,-0.5f,0,1, 0.5f,-0.5f,-0.5f,1,1, 0.5f,-0.5f,0.5f,1,0, -0.5f,-0.5f,-0.5f,0,1, 0.5f,-0.5f,0.5f,1,0, -0.5f,-0.5f,0.5f,0,0};
        ByteBuffer bb=ByteBuffer.allocateDirect(p.length*4).order(ByteOrder.nativeOrder()); FloatBuffer fb=bb.asFloatBuffer(); fb.put(p).position(0); return fb;
    }
    private void drawTexturedCube(float[] transform) {
        GLES20.glUseProgram(photoProgram);
        int p=GLES20.glGetAttribLocation(photoProgram,"aPos"), uv=GLES20.glGetAttribLocation(photoProgram,"aUv");
        Matrix.multiplyMM(mvp,0,vp,0,transform,0); GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(photoProgram,"uMVP"),1,false,mvp,0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0); GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,photoTexture);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(photoProgram,"uTexture"),0);
        texturedCube.position(0); GLES20.glEnableVertexAttribArray(p); GLES20.glVertexAttribPointer(p,3,GLES20.GL_FLOAT,false,20,texturedCube);
        texturedCube.position(3); GLES20.glEnableVertexAttribArray(uv); GLES20.glVertexAttribPointer(uv,2,GLES20.GL_FLOAT,false,20,texturedCube);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES,0,36); GLES20.glDisableVertexAttribArray(p); GLES20.glDisableVertexAttribArray(uv);
        GLES20.glUseProgram(program);
    }

    private void drawPhoto() {
        GLES20.glUseProgram(photoProgram);
        int p=GLES20.glGetAttribLocation(photoProgram,"aPos");
        int uv=GLES20.glGetAttribLocation(photoProgram,"aUv");
        int m=GLES20.glGetUniformLocation(photoProgram,"uMVP");
        Matrix.multiplyMM(mvp,0,vp,0,identity(),0);
        GLES20.glUniformMatrix4fv(m,1,false,mvp,0);
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D,photoTexture);
        GLES20.glUniform1i(GLES20.glGetUniformLocation(photoProgram,"uTexture"),0);
        photoBuffer.position(0); GLES20.glEnableVertexAttribArray(p);
        GLES20.glVertexAttribPointer(p,3,GLES20.GL_FLOAT,false,20,photoBuffer);
        photoBuffer.position(3); GLES20.glEnableVertexAttribArray(uv);
        GLES20.glVertexAttribPointer(uv,2,GLES20.GL_FLOAT,false,20,photoBuffer);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES,0,6);
        GLES20.glDisableVertexAttribArray(p); GLES20.glDisableVertexAttribArray(uv);
        GLES20.glUseProgram(program);
    }
    public void setPhotoBitmap(Bitmap bitmap) { pendingPhoto=bitmap; }

    private void draw(FloatBuffer buffer,int count,float[] transform) {
        Matrix.multiplyMM(mvp,0,vp,0,transform,0);
        GLES20.glUniformMatrix4fv(mvpLoc,1,false,mvp,0);
        buffer.position(0);
        GLES20.glEnableVertexAttribArray(posLoc);
        GLES20.glVertexAttribPointer(posLoc,3,GLES20.GL_FLOAT,false,24,buffer);
        buffer.position(3);
        GLES20.glEnableVertexAttribArray(colorLoc);
        GLES20.glVertexAttribPointer(colorLoc,3,GLES20.GL_FLOAT,false,24,buffer);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES,0,count);
        GLES20.glDisableVertexAttribArray(posLoc);
        GLES20.glDisableVertexAttribArray(colorLoc);
    }

    private void buildWorld() {
        Mesh mesh=new Mesh();
        // Long stone street and raised pavements.
        mesh.box(0,-0.18f,-8,8,0.35f,42,0.35f,0.37f,0.39f);
        mesh.box(-4.15f,0.02f,-8,0.35f,0.25f,42,0.58f,0.55f,0.49f);
        mesh.box(4.15f,0.02f,-8,0.35f,0.25f,42,0.58f,0.55f,0.49f);
        // Alley buildings, alternating blocks, windows and doors.
        for(int side=-1;side<=1;side+=2) {
            float sx=side*5.25f;
            for(int i=0;i<7;i++) {
                float bz=10-i*6.2f;
                float h=4.5f+(i%3)*1.0f;
                float r=(i%2==0)?0.67f:0.73f;
                float g=(i%3==0)?0.39f:0.53f;
                float b=(i%2==0)?0.30f:0.43f;
                mesh.box(sx,h/2f,bz,2.1f,h,5.5f,r,g,b);
                float wx=sx-side*1.08f;
                mesh.box(wx,2.7f,bz-1.0f,0.06f,1.15f,1.1f,0.18f,0.48f,0.65f);
                mesh.box(wx,2.7f,bz+1.0f,0.06f,1.15f,1.1f,0.18f,0.48f,0.65f);
                mesh.box(wx,1.05f,bz+2.0f,0.08f,2.0f,0.9f,0.25f,0.16f,0.10f);
                mesh.box(sx, h+0.12f,bz,2.35f,0.25f,5.75f,0.36f,0.22f,0.18f);
            }
        }
        // Street lamps and trees made from blocks.
        for(int i=0;i<5;i++) {
            float zz=8-i*8;
            for(int side=-1;side<=1;side+=2) {
                float xx=side*3.35f;
                mesh.box(xx,1.8f,zz,0.12f,3.6f,0.12f,0.16f,0.17f,0.18f);
                mesh.box(xx,3.55f,zz,0.48f,0.18f,0.48f,1f,0.82f,0.42f);
            }
        }
        worldCount=mesh.count();
        worldBuffer=mesh.buffer();
    }

    private FloatBuffer cubeBuffer(float r,float g,float b) {
        Mesh m=new Mesh(); m.box(0,0,0,1,1,1,r,g,b); return m.buffer();
    }

    public void setYaw(float value){yaw=value;}
    public void addPitch(float delta){pitch=Math.max(-0.75f,Math.min(0.75f,pitch+delta));}
    public synchronized void move(float side,float forward) {
        float speed=0.105f, fx=(float)Math.sin(yaw), fz=-(float)Math.cos(yaw);
        float rx=(float)Math.cos(yaw), rz=(float)Math.sin(yaw);
        float nx=Math.max(-3.35f,Math.min(3.35f,x+(rx*side+fx*(-forward))*speed));
        float nz=Math.max(-27f,Math.min(16f,z+(rz*side+fz*(-forward))*speed));
        if(!collides(nx,nz)){x=nx;z=nz;}
        if(!grounded){verticalVelocity-=0.018f;playerY+=verticalVelocity;if(playerY<=0){playerY=0;verticalVelocity=0;grounded=true;}}
    }
    public synchronized void jump(){if(grounded){verticalVelocity=0.22f;grounded=false;}}
    private boolean collides(float px,float pz){
        for(float[] b:placedBlocks) if(Math.abs(px-b[0])<0.82f && Math.abs(pz-b[2])<0.82f && playerY<b[1]+0.5f && playerY+1.7f>b[1]-0.5f)return true;
        return false;
    }
    public float[] getPosition(){return new float[]{x,z};}
    public void setRemote(String id,float px,float pz,float angle){remote.put(id,new float[]{px,pz,angle});}
    public void firePaint(){
        float dx=(float)Math.sin(yaw), dz=-(float)Math.cos(yaw);
        projectiles.add(new float[]{x,1.55f,z,dx*0.32f,0.015f,dz*0.32f,90});
        paintX=x+dx*2f; paintZ=z+dz*2f; paintFlash=8;
    }
    public void setBuildMode(boolean enabled){buildMode=enabled;}
    public boolean isBuildMode(){return buildMode;}
    public float[] placeBlock(){
        float bx=(float)Math.round(x+Math.sin(yaw)*2.5f);
        float bz=(float)Math.round(z-Math.cos(yaw)*2.5f);
        float top=-0.5f;
        for(float[] b:placedBlocks) if(Math.abs(b[0]-bx)<0.1f && Math.abs(b[2]-bz)<0.1f) top=Math.max(top,b[1]);
        float[] c=MATERIALS[selectedMaterial];
        float[] block=new float[]{bx,top+1f,bz,c[0],c[1],c[2]};
        placedBlocks.add(block); return block.clone();
    }
    public String cycleMaterial(){
        selectedMaterial=(selectedMaterial+1)%MATERIALS.length;
        return MATERIAL_NAMES[selectedMaterial];
    }
    public float[] removeBlock(){
        if(placedBlocks.isEmpty()) return null;
        float tx=x+(float)Math.sin(yaw)*2.5f, tz=z-(float)Math.cos(yaw)*2.5f;
        float[] nearest=null; double best=Double.MAX_VALUE;
        for(float[] b:placedBlocks){
            double d=Math.hypot(b[0]-tx,b[2]-tz);
            if(d<best || (Math.abs(d-best)<0.001 && nearest!=null && b[1]>nearest[1])){best=d;nearest=b;}
        }
        if(nearest!=null && best<2.2) { placedBlocks.remove(nearest); return nearest.clone(); }
        return null;
    }
    public void addRemoteBlock(float[] block){ if(block!=null && block.length>=6) placedBlocks.add(block.clone()); }
    public void removeRemoteBlock(float bx,float by,float bz){
        for(float[] b:placedBlocks) {
            if(Math.abs(b[0]-bx)<0.1f && Math.abs(b[2]-bz)<0.1f &&
               (Float.isNaN(by) || Math.abs(b[1]-by)<0.1f)) {
                placedBlocks.remove(b); break;
            }
        }
    }
    public String saveBlocks(){
        StringBuilder out=new StringBuilder();
        for(float[] b:placedBlocks){if(out.length()>0)out.append(';');for(int i=0;i<6;i++){if(i>0)out.append(',');out.append(b[i]);}}
        return out.toString();
    }
    public void loadBlocks(String data){
        placedBlocks.clear(); if(data==null || data.isEmpty())return;
        for(String row:data.split(";")) try {String[] v=row.split(",");if(v.length==6){float[] b=new float[6];for(int i=0;i<6;i++)b[i]=Float.parseFloat(v[i]);placedBlocks.add(b);}}catch(Exception ignored){}
    }
    public void fireRemotePaint(float px,float pz,float angle){
        float dx=(float)Math.sin(angle), dz=-(float)Math.cos(angle);
        projectiles.add(new float[]{px,1.55f,pz,dx*0.32f,0.015f,dz*0.32f,90});
        paintX=px+dx*2f; paintZ=pz+dz*2f; paintFlash=8;
    }

    private static class Mesh {
        private final java.util.ArrayList<Float> data=new java.util.ArrayList<>();
        int count(){return data.size()/6;}
        void vertex(float x,float y,float z,float r,float g,float b){data.add(x);data.add(y);data.add(z);data.add(r);data.add(g);data.add(b);}
        void face(float[] a,float[] b,float[] c,float[] d,float r,float g,float bl){
            vertex(a[0],a[1],a[2],r,g,bl); vertex(b[0],b[1],b[2],r,g,bl); vertex(c[0],c[1],c[2],r,g,bl);
            vertex(a[0],a[1],a[2],r,g,bl); vertex(c[0],c[1],c[2],r,g,bl); vertex(d[0],d[1],d[2],r,g,bl);
        }
        void box(float x,float y,float z,float sx,float sy,float sz,float r,float g,float b){
            float x0=x-sx/2,x1=x+sx/2,y0=y-sy/2,y1=y+sy/2,z0=z-sz/2,z1=z+sz/2;
            face(new float[]{x0,y0,z1},new float[]{x1,y0,z1},new float[]{x1,y1,z1},new float[]{x0,y1,z1},r,g,b);
            face(new float[]{x1,y0,z0},new float[]{x0,y0,z0},new float[]{x0,y1,z0},new float[]{x1,y1,z0},r*.82f,g*.82f,b*.82f);
            face(new float[]{x0,y0,z0},new float[]{x0,y0,z1},new float[]{x0,y1,z1},new float[]{x0,y1,z0},r*.72f,g*.72f,b*.72f);
            face(new float[]{x1,y0,z1},new float[]{x1,y0,z0},new float[]{x1,y1,z0},new float[]{x1,y1,z1},r*.9f,g*.9f,b*.9f);
            face(new float[]{x0,y1,z1},new float[]{x1,y1,z1},new float[]{x1,y1,z0},new float[]{x0,y1,z0},Math.min(1,r*1.15f),Math.min(1,g*1.15f),Math.min(1,b*1.15f));
            face(new float[]{x0,y0,z0},new float[]{x1,y0,z0},new float[]{x1,y0,z1},new float[]{x0,y0,z1},r*.58f,g*.58f,b*.58f);
        }
        FloatBuffer buffer(){
            ByteBuffer bb=ByteBuffer.allocateDirect(data.size()*4).order(ByteOrder.nativeOrder());
            FloatBuffer fb=bb.asFloatBuffer(); for(Float f:data) fb.put(f); fb.position(0); return fb;
        }
    }
}

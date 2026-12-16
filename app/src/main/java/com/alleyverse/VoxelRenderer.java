package com.alleyverse;

import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import java.nio.*;
import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

public class VoxelRenderer implements GLSurfaceView.Renderer {
    private final float[] vertices = {
        -1,-1,0,  1,-1,0,  0,1,0
    };
    private FloatBuffer buffer;
    private int program, position;
    private final float[] projection=new float[16], view=new float[16], mvp=new float[16];
    private final String vertex="attribute vec4 aPosition; uniform mat4 uMVP; void main(){ gl_Position=uMVP*aPosition; }";
    private final String fragment="precision mediump float; void main(){ gl_FragColor=vec4(0.20,0.65,0.48,1.0); }";
    @Override public void onSurfaceCreated(GL10 gl,EGLConfig config){
        GLES20.glClearColor(0.48f,0.72f,0.86f,1f);
        int vs=shader(GLES20.GL_VERTEX_SHADER,vertex), fs=shader(GLES20.GL_FRAGMENT_SHADER,fragment);
        program=GLES20.glCreateProgram(); GLES20.glAttachShader(program,vs); GLES20.glAttachShader(program,fs); GLES20.glLinkProgram(program);
        ByteBuffer bb=ByteBuffer.allocateDirect(vertices.length*4).order(ByteOrder.nativeOrder()); buffer=bb.asFloatBuffer(); buffer.put(vertices).position(0);
    }
    @Override public void onSurfaceChanged(GL10 gl,int w,int h){GLES20.glViewport(0,0,w,h);Matrix.frustumM(projection,0,-1,1,-1,1,2,20);}
    @Override public void onDrawFrame(GL10 gl){
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT|GLES20.GL_DEPTH_BUFFER_BIT);
        GLES20.glUseProgram(program); Matrix.setLookAtM(view,0,0,0,4,0,0,0,0,1,0); Matrix.multiplyMM(mvp,0,projection,0,view,0);
        int m=GLES20.glGetUniformLocation(program,"uMVP"); GLES20.glUniformMatrix4fv(m,1,false,mvp,0);
        position=GLES20.glGetAttribLocation(program,"aPosition"); GLES20.glEnableVertexAttribArray(position); GLES20.glVertexAttribPointer(position,3,GLES20.GL_FLOAT,false,0,buffer);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES,0,3); GLES20.glDisableVertexAttribArray(position);
    }
    private int shader(int type,String src){int s=GLES20.glCreateShader(type);GLES20.glShaderSource(s,src);GLES20.glCompileShader(s);return s;}
}

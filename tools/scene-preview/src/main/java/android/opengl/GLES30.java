package android.opengl;

import java.nio.Buffer;
import java.nio.FloatBuffer;
import org.lwjgl.opengles.GLES20;
import org.lwjgl.system.MemoryUtil;

/** Desktop shim mapping the Android GLES API used by the app onto LWJGL. */
public class GLES30 {
    public static final int GL_VERTEX_SHADER = GLES20.GL_VERTEX_SHADER;
    public static final int GL_FRAGMENT_SHADER = GLES20.GL_FRAGMENT_SHADER;
    public static final int GL_LINK_STATUS = GLES20.GL_LINK_STATUS;
    public static final int GL_COMPILE_STATUS = GLES20.GL_COMPILE_STATUS;
    public static final int GL_ARRAY_BUFFER = GLES20.GL_ARRAY_BUFFER;
    public static final int GL_STATIC_DRAW = GLES20.GL_STATIC_DRAW;
    public static final int GL_DYNAMIC_DRAW = GLES20.GL_DYNAMIC_DRAW;
    public static final int GL_FLOAT = GLES20.GL_FLOAT;
    public static final int GL_TRIANGLES = GLES20.GL_TRIANGLES;
    public static final int GL_POINTS = GLES20.GL_POINTS;
    public static final int GL_COLOR_BUFFER_BIT = GLES20.GL_COLOR_BUFFER_BIT;
    public static final int GL_DEPTH_BUFFER_BIT = GLES20.GL_DEPTH_BUFFER_BIT;
    public static final int GL_DEPTH_TEST = GLES20.GL_DEPTH_TEST;
    public static final int GL_LEQUAL = GLES20.GL_LEQUAL;
    public static final int GL_CULL_FACE = GLES20.GL_CULL_FACE;
    public static final int GL_BLEND = GLES20.GL_BLEND;
    public static final int GL_ONE = GLES20.GL_ONE;
    public static final int GL_ONE_MINUS_SRC_ALPHA = GLES20.GL_ONE_MINUS_SRC_ALPHA;
    public static final int GL_POLYGON_OFFSET_FILL = GLES20.GL_POLYGON_OFFSET_FILL;

    public static int glCreateShader(int t) { return GLES20.glCreateShader(t); }
    public static void glShaderSource(int s, String src) { GLES20.glShaderSource(s, src); }
    public static void glCompileShader(int s) { GLES20.glCompileShader(s); }
    public static void glGetShaderiv(int s, int p, int[] out, int off) { out[off] = GLES20.glGetShaderi(s, p); }
    public static String glGetShaderInfoLog(int s) { return GLES20.glGetShaderInfoLog(s); }
    public static int glCreateProgram() { return GLES20.glCreateProgram(); }
    public static void glAttachShader(int p, int s) { GLES20.glAttachShader(p, s); }
    public static void glLinkProgram(int p) { GLES20.glLinkProgram(p); }
    public static void glGetProgramiv(int p, int n, int[] out, int off) { out[off] = GLES20.glGetProgrami(p, n); }
    public static String glGetProgramInfoLog(int p) { return GLES20.glGetProgramInfoLog(p); }
    public static void glUseProgram(int p) { GLES20.glUseProgram(p); }
    public static int glGetUniformLocation(int p, String n) { return GLES20.glGetUniformLocation(p, n); }
    public static void glUniformMatrix4fv(int l, int c, boolean t, float[] v, int off) {
        float[] m = new float[16]; System.arraycopy(v, off, m, 0, 16); GLES20.glUniformMatrix4fv(l, t, m);
    }
    public static void glUniform3f(int l, float a, float b, float c) { GLES20.glUniform3f(l, a, b, c); }
    public static void glUniform2f(int l, float a, float b) { GLES20.glUniform2f(l, a, b); }
    public static void glUniform4f(int l, float a, float b, float c, float d) { GLES20.glUniform4f(l, a, b, c, d); }
    public static void glUniform1f(int l, float a) { GLES20.glUniform1f(l, a); }
    public static void glUniform1i(int l, int a) { GLES20.glUniform1i(l, a); }
    public static void glGenBuffers(int n, int[] ids, int off) { for (int i = 0; i < n; i++) ids[off + i] = GLES20.glGenBuffers(); }
    public static void glBindBuffer(int t, int b) { GLES20.glBindBuffer(t, b); }
    public static void glBufferData(int t, int size, Buffer data, int usage) {
        if (data == null) GLES20.glBufferData(t, (long) size, usage);
        else GLES20.nglBufferData(t, size, MemoryUtil.memAddress((FloatBuffer) data), usage);
    }
    public static void glBufferSubData(int t, int off, int size, Buffer data) {
        GLES20.nglBufferSubData(t, off, size, MemoryUtil.memAddress((FloatBuffer) data));
    }
    public static void glEnableVertexAttribArray(int i) { GLES20.glEnableVertexAttribArray(i); }
    public static void glDisableVertexAttribArray(int i) { GLES20.glDisableVertexAttribArray(i); }
    public static void glVertexAttribPointer(int i, int s, int t, boolean n, int stride, int off) { GLES20.glVertexAttribPointer(i, s, t, n, stride, (long) off); }
    public static void glDrawArrays(int m, int f, int c) { GLES20.glDrawArrays(m, f, c); }
    public static void glViewport(int x, int y, int w, int h) { GLES20.glViewport(x, y, w, h); }
    public static void glClearColor(float r, float g, float b, float a) { GLES20.glClearColor(r, g, b, a); }
    public static void glClear(int m) { GLES20.glClear(m); }
    public static void glEnable(int c) { GLES20.glEnable(c); }
    public static void glDisable(int c) { GLES20.glDisable(c); }
    public static void glDepthFunc(int f) { GLES20.glDepthFunc(f); }
    public static void glDepthMask(boolean f) { GLES20.glDepthMask(f); }
    public static void glBlendFunc(int a, int b) { GLES20.glBlendFunc(a, b); }
    public static void glPolygonOffset(float a, float b) { GLES20.glPolygonOffset(a, b); }
}

package android.opengl;

import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.Arrays;
import org.lwjgl.opengles.GLES20;
import org.lwjgl.system.MemoryUtil;

/** Desktop shim mapping the Android GLES 3.0 API used by the app onto LWJGL. */
public class GLES30 {
    public static final int GL_VERTEX_SHADER = 0x8B31;
    public static final int GL_FRAGMENT_SHADER = 0x8B30;
    public static final int GL_LINK_STATUS = 0x8B82;
    public static final int GL_COMPILE_STATUS = 0x8B81;
    public static final int GL_ARRAY_BUFFER = 0x8892;
    public static final int GL_ELEMENT_ARRAY_BUFFER = 0x8893;
    public static final int GL_STATIC_DRAW = 0x88E4;
    public static final int GL_DYNAMIC_DRAW = 0x88E8;
    public static final int GL_BYTE = 0x1400;
    public static final int GL_UNSIGNED_BYTE = 0x1401;
    public static final int GL_UNSIGNED_SHORT = 0x1403;
    public static final int GL_UNSIGNED_INT = 0x1405;
    public static final int GL_FLOAT = 0x1406;
    public static final int GL_HALF_FLOAT = 0x140B;
    public static final int GL_UNSIGNED_INT_2_10_10_10_REV = 0x8368;
    public static final int GL_TRIANGLES = 0x0004;
    public static final int GL_TRIANGLE_STRIP = 0x0005;
    public static final int GL_POINTS = 0x0000;
    public static final int GL_COLOR_BUFFER_BIT = 0x4000;
    public static final int GL_DEPTH_BUFFER_BIT = 0x0100;
    public static final int GL_DEPTH_TEST = 0x0B71;
    public static final int GL_LEQUAL = 0x0203;
    public static final int GL_CULL_FACE = 0x0B44;
    public static final int GL_BACK = 0x0405;
    public static final int GL_FRONT = 0x0404;
    public static final int GL_BLEND = 0x0BE2;
    public static final int GL_ONE = 1;
    public static final int GL_ONE_MINUS_SRC_ALPHA = 0x0303;
    public static final int GL_POLYGON_OFFSET_FILL = 0x8037;
    public static final int GL_NONE = 0;
    public static final int GL_NEAREST = 0x2600;
    public static final int GL_LINEAR = 0x2601;
    public static final int GL_LINEAR_MIPMAP_LINEAR = 0x2703;
    public static final int GL_REPEAT = 0x2901;
    public static final int GL_CLAMP_TO_EDGE = 0x812F;
    public static final int GL_TEXTURE_2D = 0x0DE1;
    public static final int GL_TEXTURE_3D = 0x806F;
    public static final int GL_TEXTURE0 = 0x84C0;
    public static final int GL_TEXTURE1 = 0x84C1;
    public static final int GL_TEXTURE_MAG_FILTER = 0x2800;
    public static final int GL_TEXTURE_MIN_FILTER = 0x2801;
    public static final int GL_TEXTURE_WRAP_S = 0x2802;
    public static final int GL_TEXTURE_WRAP_T = 0x2803;
    public static final int GL_TEXTURE_WRAP_R = 0x8072;
    public static final int GL_TEXTURE_COMPARE_MODE = 0x884C;
    public static final int GL_TEXTURE_COMPARE_FUNC = 0x884D;
    public static final int GL_COMPARE_REF_TO_TEXTURE = 0x884E;
    public static final int GL_RGBA = 0x1908;
    public static final int GL_RGBA8 = 0x8058;
    public static final int GL_RGBA16F = 0x881A;
    public static final int GL_RGB10_A2 = 0x8059;
    public static final int GL_DEPTH_COMPONENT = 0x1902;
    public static final int GL_DEPTH_COMPONENT24 = 0x81A6;
    public static final int GL_FRAMEBUFFER = 0x8D40;
    public static final int GL_READ_FRAMEBUFFER = 0x8CA8;
    public static final int GL_DRAW_FRAMEBUFFER = 0x8CA9;
    public static final int GL_RENDERBUFFER = 0x8D41;
    public static final int GL_COLOR_ATTACHMENT0 = 0x8CE0;
    public static final int GL_DEPTH_ATTACHMENT = 0x8D00;
    public static final int GL_COLOR = 0x1800;
    public static final int GL_FRAMEBUFFER_COMPLETE = 0x8CD5;
    public static final int GL_EXTENSIONS = 0x1F03;
    public static final int GL_MAX_SAMPLES = 0x8D57;

    private static long addr(Buffer b) {
        if (b == null) return 0L;
        if (b instanceof ByteBuffer) return MemoryUtil.memAddress((ByteBuffer) b);
        if (b instanceof FloatBuffer) return MemoryUtil.memAddress((FloatBuffer) b);
        if (b instanceof ShortBuffer) return MemoryUtil.memAddress((ShortBuffer) b);
        if (b instanceof IntBuffer) return MemoryUtil.memAddress((IntBuffer) b);
        throw new IllegalArgumentException("unsupported buffer " + b.getClass());
    }

    private static float[] slice(float[] v, int off, int n) { return Arrays.copyOfRange(v, off, off + n); }

    // shaders and programs
    public static int glCreateShader(int t) { return GLES20.glCreateShader(t); }
    public static void glShaderSource(int s, String src) { GLES20.glShaderSource(s, src); }
    public static void glCompileShader(int s) { GLES20.glCompileShader(s); }
    public static void glGetShaderiv(int s, int p, int[] out, int off) { out[off] = GLES20.glGetShaderi(s, p); }
    public static String glGetShaderInfoLog(int s) { return GLES20.glGetShaderInfoLog(s); }
    public static void glDeleteShader(int s) { GLES20.glDeleteShader(s); }
    public static int glCreateProgram() { return GLES20.glCreateProgram(); }
    public static void glAttachShader(int p, int s) { GLES20.glAttachShader(p, s); }
    public static void glLinkProgram(int p) { GLES20.glLinkProgram(p); }
    public static void glGetProgramiv(int p, int n, int[] out, int off) { out[off] = GLES20.glGetProgrami(p, n); }
    public static String glGetProgramInfoLog(int p) { return GLES20.glGetProgramInfoLog(p); }
    public static void glUseProgram(int p) { GLES20.glUseProgram(p); }
    public static int glGetUniformLocation(int p, String n) { return GLES20.glGetUniformLocation(p, n); }

    // uniforms
    public static void glUniformMatrix4fv(int l, int c, boolean t, float[] v, int off) { GLES20.glUniformMatrix4fv(l, t, slice(v, off, 16 * c)); }
    public static void glUniform3fv(int l, int c, float[] v, int off) { GLES20.glUniform3fv(l, slice(v, off, 3 * c)); }
    public static void glUniform4fv(int l, int c, float[] v, int off) { GLES20.glUniform4fv(l, slice(v, off, 4 * c)); }
    public static void glUniform3f(int l, float a, float b, float c) { GLES20.glUniform3f(l, a, b, c); }
    public static void glUniform2f(int l, float a, float b) { GLES20.glUniform2f(l, a, b); }
    public static void glUniform4f(int l, float a, float b, float c, float d) { GLES20.glUniform4f(l, a, b, c, d); }
    public static void glUniform1f(int l, float a) { GLES20.glUniform1f(l, a); }
    public static void glUniform1i(int l, int a) { GLES20.glUniform1i(l, a); }

    // buffers and vertex arrays
    public static void glGenBuffers(int n, int[] ids, int off) { for (int i = 0; i < n; i++) ids[off + i] = GLES20.glGenBuffers(); }
    public static void glBindBuffer(int t, int b) { GLES20.glBindBuffer(t, b); }
    public static void glBufferData(int t, int size, Buffer data, int usage) {
        if (data == null) GLES20.glBufferData(t, (long) size, usage);
        else GLES20.nglBufferData(t, size, addr(data), usage);
    }
    public static void glBufferSubData(int t, int off, int size, Buffer data) { GLES20.nglBufferSubData(t, off, size, addr(data)); }
    public static void glGenVertexArrays(int n, int[] ids, int off) { for (int i = 0; i < n; i++) ids[off + i] = org.lwjgl.opengles.GLES30.glGenVertexArrays(); }
    public static void glBindVertexArray(int v) { org.lwjgl.opengles.GLES30.glBindVertexArray(v); }
    public static void glEnableVertexAttribArray(int i) { GLES20.glEnableVertexAttribArray(i); }
    public static void glDisableVertexAttribArray(int i) { GLES20.glDisableVertexAttribArray(i); }
    public static void glVertexAttribPointer(int i, int s, int t, boolean n, int stride, int off) { GLES20.glVertexAttribPointer(i, s, t, n, stride, (long) off); }
    public static void glVertexAttribDivisor(int i, int d) { org.lwjgl.opengles.GLES30.glVertexAttribDivisor(i, d); }

    // drawing
    public static void glDrawArrays(int m, int f, int c) { GLES20.glDrawArrays(m, f, c); }
    public static void glDrawArraysInstanced(int m, int f, int c, int n) { org.lwjgl.opengles.GLES30.glDrawArraysInstanced(m, f, c, n); }
    public static void glDrawElements(int m, int c, int t, int off) { GLES20.glDrawElements(m, c, t, (long) off); }
    public static void glDrawElementsInstanced(int m, int c, int t, int off, int n) { org.lwjgl.opengles.GLES30.glDrawElementsInstanced(m, c, t, (long) off, n); }

    // state
    public static void glViewport(int x, int y, int w, int h) { GLES20.glViewport(x, y, w, h); }
    public static void glClearColor(float r, float g, float b, float a) { GLES20.glClearColor(r, g, b, a); }
    public static void glClear(int m) { GLES20.glClear(m); }
    public static void glEnable(int c) { GLES20.glEnable(c); }
    public static void glDisable(int c) { GLES20.glDisable(c); }
    public static void glDepthFunc(int f) { GLES20.glDepthFunc(f); }
    public static void glDepthMask(boolean f) { GLES20.glDepthMask(f); }
    public static void glBlendFunc(int a, int b) { GLES20.glBlendFunc(a, b); }
    public static void glPolygonOffset(float a, float b) { GLES20.glPolygonOffset(a, b); }
    public static void glCullFace(int m) { GLES20.glCullFace(m); }
    public static String glGetString(int n) { return GLES20.glGetString(n); }
    public static void glGetIntegerv(int p, int[] out, int off) { out[off] = GLES20.glGetInteger(p); }

    // textures
    public static void glGenTextures(int n, int[] ids, int off) { for (int i = 0; i < n; i++) ids[off + i] = GLES20.glGenTextures(); }
    public static void glDeleteTextures(int n, int[] ids, int off) { for (int i = 0; i < n; i++) GLES20.glDeleteTextures(ids[off + i]); }
    public static void glBindTexture(int t, int id) { GLES20.glBindTexture(t, id); }
    public static void glActiveTexture(int u) { GLES20.glActiveTexture(u); }
    public static void glTexParameteri(int t, int p, int v) { GLES20.glTexParameteri(t, p, v); }
    public static void glGenerateMipmap(int t) { GLES20.glGenerateMipmap(t); }
    public static void glTexImage2D(int t, int level, int internal, int w, int h, int border, int format, int type, Buffer data) {
        GLES20.nglTexImage2D(t, level, internal, w, h, border, format, type, addr(data));
    }
    public static void glTexImage3D(int t, int level, int internal, int w, int h, int d, int border, int format, int type, Buffer data) {
        org.lwjgl.opengles.GLES30.nglTexImage3D(t, level, internal, w, h, d, border, format, type, addr(data));
    }

    // framebuffers
    public static void glGenFramebuffers(int n, int[] ids, int off) { for (int i = 0; i < n; i++) ids[off + i] = GLES20.glGenFramebuffers(); }
    public static void glDeleteFramebuffers(int n, int[] ids, int off) { for (int i = 0; i < n; i++) GLES20.glDeleteFramebuffers(ids[off + i]); }
    public static void glBindFramebuffer(int t, int id) { GLES20.glBindFramebuffer(t, id); }
    public static void glFramebufferTexture2D(int t, int a, int tt, int tex, int level) { GLES20.glFramebufferTexture2D(t, a, tt, tex, level); }
    public static void glFramebufferRenderbuffer(int t, int a, int rt, int rb) { GLES20.glFramebufferRenderbuffer(t, a, rt, rb); }
    public static int glCheckFramebufferStatus(int t) { return GLES20.glCheckFramebufferStatus(t); }
    public static void glGenRenderbuffers(int n, int[] ids, int off) { for (int i = 0; i < n; i++) ids[off + i] = GLES20.glGenRenderbuffers(); }
    public static void glDeleteRenderbuffers(int n, int[] ids, int off) { for (int i = 0; i < n; i++) GLES20.glDeleteRenderbuffers(ids[off + i]); }
    public static void glBindRenderbuffer(int t, int id) { GLES20.glBindRenderbuffer(t, id); }
    public static void glRenderbufferStorage(int t, int f, int w, int h) { GLES20.glRenderbufferStorage(t, f, w, h); }
    public static void glRenderbufferStorageMultisample(int t, int s, int f, int w, int h) { org.lwjgl.opengles.GLES30.glRenderbufferStorageMultisample(t, s, f, w, h); }
    public static void glBlitFramebuffer(int a, int b, int c, int d, int e, int f, int g, int h, int mask, int filter) {
        org.lwjgl.opengles.GLES30.glBlitFramebuffer(a, b, c, d, e, f, g, h, mask, filter);
    }
    public static void glInvalidateFramebuffer(int t, int n, int[] att, int off) { org.lwjgl.opengles.GLES30.glInvalidateFramebuffer(t, Arrays.copyOfRange(att, off, off + n)); }
    public static void glDrawBuffers(int n, int[] bufs, int off) { org.lwjgl.opengles.GLES30.glDrawBuffers(Arrays.copyOfRange(bufs, off, off + n)); }
    public static void glReadBuffer(int b) { org.lwjgl.opengles.GLES30.glReadBuffer(b); }
}

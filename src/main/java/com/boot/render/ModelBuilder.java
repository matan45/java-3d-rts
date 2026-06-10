package com.boot.render;

import com.boot.render.ProceduralTexture.Tile;
import org.joml.Matrix3f;
import org.joml.Vector3f;
import org.lwjgl.BufferUtils;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;

/**
 * Assembles a static TexturedMesh out of textured boxes and prisms with
 * transforms baked into the vertices — one draw call per finished model.
 * Models are built in unit-local space: Y up from 0, facing +Z.
 */
public final class ModelBuilder {

    private final List<Float> verts = new ArrayList<>();
    private final List<Integer> indices = new ArrayList<>();
    private final Vector3f tmp = new Vector3f();
    private final Vector3f tmpN = new Vector3f();

    public ModelBuilder box(Tile tile, float cx, float cy, float cz,
                            float hx, float hy, float hz) {
        return box(tile, cx, cy, cz, hx, hy, hz, null);
    }

    public ModelBuilder boxRotX(Tile tile, float cx, float cy, float cz,
                                float hx, float hy, float hz, float angle) {
        return box(tile, cx, cy, cz, hx, hy, hz, new Matrix3f().rotationX(angle));
    }

    public ModelBuilder boxRotY(Tile tile, float cx, float cy, float cz,
                                float hx, float hy, float hz, float angle) {
        return box(tile, cx, cy, cz, hx, hy, hz, new Matrix3f().rotationY(angle));
    }

    private ModelBuilder box(Tile tile, float cx, float cy, float cz,
                             float hx, float hy, float hz, Matrix3f rot) {
        // 6 faces: +Z -Z +X -X +Y -Y
        face(tile, rot, cx, cy, cz,
                -hx, -hy, hz,   hx, -hy, hz,   hx, hy, hz,   -hx, hy, hz,   0, 0, 1);
        face(tile, rot, cx, cy, cz,
                hx, -hy, -hz,   -hx, -hy, -hz,   -hx, hy, -hz,   hx, hy, -hz,   0, 0, -1);
        face(tile, rot, cx, cy, cz,
                hx, -hy, hz,   hx, -hy, -hz,   hx, hy, -hz,   hx, hy, hz,   1, 0, 0);
        face(tile, rot, cx, cy, cz,
                -hx, -hy, -hz,   -hx, -hy, hz,   -hx, hy, hz,   -hx, hy, -hz,   -1, 0, 0);
        face(tile, rot, cx, cy, cz,
                -hx, hy, hz,   hx, hy, hz,   hx, hy, -hz,   -hx, hy, -hz,   0, 1, 0);
        face(tile, rot, cx, cy, cz,
                -hx, -hy, -hz,   hx, -hy, -hz,   hx, -hy, hz,   -hx, -hy, hz,   0, -1, 0);
        return this;
    }

    /** Vertical n-sided prism (towers, stacks, poles). */
    public ModelBuilder prismY(Tile tile, float cx, float cy, float cz,
                               float radius, float halfH, int sides) {
        int base = verts.size() / 8;
        for (int i = 0; i < sides; i++) {
            double a0 = (Math.PI * 2 * i) / sides;
            double a1 = (Math.PI * 2 * (i + 1)) / sides;
            float x0 = (float) Math.cos(a0) * radius, z0 = (float) Math.sin(a0) * radius;
            float x1 = (float) Math.cos(a1) * radius, z1 = (float) Math.sin(a1) * radius;
            float nx = (float) Math.cos((a0 + a1) * 0.5), nz = (float) Math.sin((a0 + a1) * 0.5);
            int v = verts.size() / 8;
            put(cx + x0, cy - halfH, cz + z0, nx, 0, nz, tile.u0(), tile.v1());
            put(cx + x1, cy - halfH, cz + z1, nx, 0, nz, tile.u1(), tile.v1());
            put(cx + x1, cy + halfH, cz + z1, nx, 0, nz, tile.u1(), tile.v0());
            put(cx + x0, cy + halfH, cz + z0, nx, 0, nz, tile.u0(), tile.v0());
            quad(v);
        }
        // top cap fan
        int center = verts.size() / 8;
        put(cx, cy + halfH, cz, 0, 1, 0, (tile.u0() + tile.u1()) * 0.5f, (tile.v0() + tile.v1()) * 0.5f);
        for (int i = 0; i < sides; i++) {
            double a = (Math.PI * 2 * i) / sides;
            put(cx + (float) Math.cos(a) * radius, cy + halfH, cz + (float) Math.sin(a) * radius,
                    0, 1, 0, tile.u0(), tile.v0());
        }
        for (int i = 0; i < sides; i++) {
            indices.add(center);
            indices.add(center + 1 + (i + 1) % sides);
            indices.add(center + 1 + i);
        }
        return this;
    }

    /** Horizontal n-sided prism along +Z (gun barrels). */
    public ModelBuilder prismZ(Tile tile, float cx, float cy, float cz,
                               float radius, float halfLen, int sides) {
        for (int i = 0; i < sides; i++) {
            double a0 = (Math.PI * 2 * i) / sides;
            double a1 = (Math.PI * 2 * (i + 1)) / sides;
            float x0 = (float) Math.cos(a0) * radius, y0 = (float) Math.sin(a0) * radius;
            float x1 = (float) Math.cos(a1) * radius, y1 = (float) Math.sin(a1) * radius;
            float nx = (float) Math.cos((a0 + a1) * 0.5), ny = (float) Math.sin((a0 + a1) * 0.5);
            int v = verts.size() / 8;
            put(cx + x0, cy + y0, cz - halfLen, nx, ny, 0, tile.u0(), tile.v1());
            put(cx + x1, cy + y1, cz - halfLen, nx, ny, 0, tile.u1(), tile.v1());
            put(cx + x1, cy + y1, cz + halfLen, nx, ny, 0, tile.u1(), tile.v0());
            put(cx + x0, cy + y0, cz + halfLen, nx, ny, 0, tile.u0(), tile.v0());
            quad(v);
        }
        return this;
    }

    private void face(Tile tile, Matrix3f rot, float cx, float cy, float cz,
                      float x0, float y0, float z0, float x1, float y1, float z1,
                      float x2, float y2, float z2, float x3, float y3, float z3,
                      float nx, float ny, float nz) {
        int v = verts.size() / 8;
        putRot(rot, cx, cy, cz, x0, y0, z0, nx, ny, nz, tile.u0(), tile.v1());
        putRot(rot, cx, cy, cz, x1, y1, z1, nx, ny, nz, tile.u1(), tile.v1());
        putRot(rot, cx, cy, cz, x2, y2, z2, nx, ny, nz, tile.u1(), tile.v0());
        putRot(rot, cx, cy, cz, x3, y3, z3, nx, ny, nz, tile.u0(), tile.v0());
        quad(v);
    }

    private void putRot(Matrix3f rot, float cx, float cy, float cz,
                        float x, float y, float z,
                        float nx, float ny, float nz, float u, float v) {
        tmp.set(x, y, z);
        tmpN.set(nx, ny, nz);
        if (rot != null) {
            rot.transform(tmp);
            rot.transform(tmpN);
        }
        put(cx + tmp.x, cy + tmp.y, cz + tmp.z, tmpN.x, tmpN.y, tmpN.z, u, v);
    }

    private void put(float x, float y, float z, float nx, float ny, float nz, float u, float v) {
        verts.add(x); verts.add(y); verts.add(z);
        verts.add(nx); verts.add(ny); verts.add(nz);
        verts.add(u); verts.add(v);
    }

    private void quad(int v) {
        indices.add(v); indices.add(v + 1); indices.add(v + 2);
        indices.add(v); indices.add(v + 2); indices.add(v + 3);
    }

    public TexturedMesh build() {
        FloatBuffer vb = BufferUtils.createFloatBuffer(verts.size());
        for (float f : verts) vb.put(f);
        vb.flip();
        IntBuffer ib = BufferUtils.createIntBuffer(indices.size());
        for (int i : indices) ib.put(i);
        ib.flip();
        return new TexturedMesh(vb, ib);
    }
}

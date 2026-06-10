package com.boot.render;

import org.lwjgl.BufferUtils;

import java.nio.ByteBuffer;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE;
import static org.lwjgl.opengl.GL13.GL_TEXTURE0;
import static org.lwjgl.opengl.GL13.glActiveTexture;

/**
 * 256x256 RGBA atlas generated at startup — camo, paint, concrete, windows,
 * hazard stripes etc. No image assets. Pure magenta (255,0,255) is the
 * team-color mask the model shader swaps for the owning team's color.
 * Deterministic: same atlas every run.
 */
public final class ProceduralTexture {

    public static final int SIZE = 256;
    public static final int TILE = 64;

    /** Atlas tiles; ordinal → (col, row) in a 4x4 grid. */
    public enum Tile {
        CAMO, DESERT, GUNMETAL, TEAM,
        CONCRETE, ROOF, WINDOWS, HAZARD,
        RUBBER, CRATE;

        public float u0() { return ((ordinal() % 4) * TILE + INSET) / (float) SIZE; }
        public float v0() { return ((ordinal() / 4) * TILE + INSET) / (float) SIZE; }
        public float u1() { return ((ordinal() % 4) * TILE + TILE - INSET) / (float) SIZE; }
        public float v1() { return ((ordinal() / 4) * TILE + TILE - INSET) / (float) SIZE; }
    }

    private static final int INSET = 6; // keep linear filtering inside the tile

    private final int textureId;

    public ProceduralTexture() {
        ByteBuffer pixels = BufferUtils.createByteBuffer(SIZE * SIZE * 4);
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                int tileIdx = (y / TILE) * 4 + (x / TILE);
                int lx = x % TILE;
                int ly = y % TILE;
                int rgb = tileIdx < Tile.values().length
                        ? paint(Tile.values()[tileIdx], lx, ly)
                        : 0x808080;
                pixels.put((byte) ((rgb >> 16) & 0xFF));
                pixels.put((byte) ((rgb >> 8) & 0xFF));
                pixels.put((byte) (rgb & 0xFF));
                pixels.put((byte) 0xFF);
            }
        }
        pixels.flip();

        textureId = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, textureId);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, SIZE, SIZE, 0, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glBindTexture(GL_TEXTURE_2D, 0);
    }

    private static int paint(Tile tile, int x, int y) {
        return switch (tile) {
            case CAMO -> blotch(x, y, 11, 0x4F5C3A, 0x39452B, 0x5E6B43);
            case DESERT -> blotch(x, y, 23, 0x9C8B5E, 0x84744C, 0xAD9C6E);
            case GUNMETAL -> shade(0x383C42, noise(x / 5, y, 31), 10);
            case TEAM -> 0xFF00FF; // team-color mask
            case CONCRETE -> {
                int base = shade(0x9A9890, noise(x / 3, y / 3, 41), 14);
                yield (y % 16 == 0 || x % 32 == 0) ? darken(base, 28) : base;
            }
            case ROOF -> {
                int base = shade(0x6E7378, noise(x / 4, y / 4, 53), 10);
                yield (y % 8 == 0) ? darken(base, 24) : base;
            }
            case WINDOWS -> {
                boolean frame = x % 16 < 3 || y % 12 < 3;
                if (frame) yield 0x3A3F46;
                boolean lit = noise(x / 16, y / 12, 67) > 200;
                yield lit ? 0xC9D27A : 0x27313D;
            }
            case HAZARD -> ((x + y) / 10) % 2 == 0 ? 0xC9A22A : 0x26241E;
            case RUBBER -> shade(0x1E1F22, noise(x / 2, y / 2, 79), 8);
            case CRATE -> {
                int base = shade(0xB08A3E, noise(x / 4, y / 4, 97), 16);
                yield (x % 21 < 2 || y % 21 < 2) ? darken(base, 40) : base;
            }
        };
    }

    /** Two-octave value-noise blotches between three camo tones. */
    private static int blotch(int x, int y, int seed, int base, int dark, int light) {
        int n = (noise(x / 12, y / 12, seed) * 3 + noise(x / 5, y / 5, seed + 7)) / 4;
        if (n < 95) return dark;
        if (n > 175) return light;
        return base;
    }

    private static int noise(int x, int y, int seed) {
        int h = x * 374761393 + y * 668265263 + seed * 1442695041;
        h = (h ^ (h >>> 13)) * 1274126177;
        return (h ^ (h >>> 16)) & 0xFF;
    }

    private static int shade(int rgb, int n, int amplitude) {
        int d = (n - 128) * amplitude / 128;
        int r = clamp(((rgb >> 16) & 0xFF) + d);
        int g = clamp(((rgb >> 8) & 0xFF) + d);
        int b = clamp((rgb & 0xFF) + d);
        return (r << 16) | (g << 8) | b;
    }

    private static int darken(int rgb, int amount) {
        int r = clamp(((rgb >> 16) & 0xFF) - amount);
        int g = clamp(((rgb >> 8) & 0xFF) - amount);
        int b = clamp((rgb & 0xFF) - amount);
        return (r << 16) | (g << 8) | b;
    }

    private static int clamp(int v) {
        return v < 0 ? 0 : Math.min(v, 255);
    }

    public void bind(int unit) {
        glActiveTexture(GL_TEXTURE0 + unit);
        glBindTexture(GL_TEXTURE_2D, textureId);
    }

    public void dispose() {
        glDeleteTextures(textureId);
    }
}

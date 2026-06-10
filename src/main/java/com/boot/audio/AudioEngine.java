package com.boot.audio;

import com.boot.core.GameEvents;
import org.joml.Vector3f;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.ALCCapabilities;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.Random;

/**
 * OpenAL positional audio with procedurally synthesized clips — no sound
 * assets needed. Pure GameEvents consumer; fails safe to silence when no
 * audio device exists (e.g. CI).
 */
public final class AudioEngine {

    private static final int SAMPLE_RATE = 22050;
    private static final int SOURCE_POOL = 12;
    private static final int MAX_GUNSHOTS_PER_TICK = 2;
    private static final int MAX_EXPLOSIONS_PER_TICK = 3;

    private boolean enabled;
    private long device;
    private long context;
    private int gunshotBuffer;
    private int explosionBuffer;
    private int[] sources;

    public void init() {
        try {
            device = ALC10.alcOpenDevice((ByteBuffer) null);
            if (device == 0L) return;
            context = ALC10.alcCreateContext(device, (IntBuffer) null);
            if (context == 0L) return;
            ALC10.alcMakeContextCurrent(context);
            ALCCapabilities alcCaps = ALC.createCapabilities(device);
            AL.createCapabilities(alcCaps);

            gunshotBuffer = synthesize(0.06f, 0.012f, 4, 1f);
            explosionBuffer = synthesize(0.55f, 0.16f, 14, 0.9f);

            sources = new int[SOURCE_POOL];
            for (int i = 0; i < SOURCE_POOL; i++) {
                sources[i] = AL10.alGenSources();
                AL10.alSourcef(sources[i], AL10.AL_REFERENCE_DISTANCE, 25f);
                AL10.alSourcef(sources[i], AL10.AL_MAX_DISTANCE, 240f);
                AL10.alSourcef(sources[i], AL10.AL_ROLLOFF_FACTOR, 1.4f);
            }
            AL10.alDistanceModel(AL11.AL_LINEAR_DISTANCE_CLAMPED);
            enabled = true;
        } catch (Throwable t) {
            System.err.println("[audio] disabled: " + t.getMessage());
            enabled = false;
        }
    }

    /** Decaying filtered noise burst — reads as gunfire (short) or explosion (long). */
    private static int synthesize(float seconds, float decaySeconds, int lowpassWindow, float gain) {
        int n = (int) (seconds * SAMPLE_RATE);
        ShortBuffer pcm = MemoryUtil.memAllocShort(n);
        try {
            Random rng = new Random(0xA0D10L);
            float[] raw = new float[n];
            for (int i = 0; i < n; i++) {
                float env = (float) Math.exp(-i / (decaySeconds * SAMPLE_RATE));
                raw[i] = (rng.nextFloat() * 2f - 1f) * env;
            }
            // moving average = crude lowpass; wider window = deeper boom
            float acc = 0f;
            for (int i = 0; i < n; i++) {
                acc += raw[i];
                if (i >= lowpassWindow) acc -= raw[i - lowpassWindow];
                float v = (acc / lowpassWindow) * gain;
                pcm.put((short) (Math.max(-1f, Math.min(1f, v)) * Short.MAX_VALUE));
            }
            pcm.flip();
            int buffer = AL10.alGenBuffers();
            AL10.alBufferData(buffer, AL10.AL_FORMAT_MONO16, pcm, SAMPLE_RATE);
            return buffer;
        } finally {
            MemoryUtil.memFree(pcm);
        }
    }

    public void setListener(Vector3f pos) {
        if (!enabled) return;
        AL10.alListener3f(AL10.AL_POSITION, pos.x, pos.y + 30f, pos.z);
    }

    public void consume(GameEvents events) {
        if (!enabled) return;
        int shots = 0;
        int booms = 0;
        for (GameEvents.Event e : events.events()) {
            switch (e.type()) {
                case UNIT_FIRED -> {
                    if (shots++ < MAX_GUNSHOTS_PER_TICK) {
                        play(gunshotBuffer, e.x(), e.y(), e.z(), 0.30f, 1f);
                    }
                }
                case EXPLOSION -> {
                    if (booms++ < MAX_EXPLOSIONS_PER_TICK) {
                        play(explosionBuffer, e.x(), e.y(), e.z(), 0.65f, 1.1f);
                    }
                }
                case BUILDING_DESTROYED -> play(explosionBuffer, e.x(), e.y(), e.z(), 1.0f, 0.7f);
                default -> {}
            }
        }
    }

    private void play(int buffer, float x, float y, float z, float gain, float pitch) {
        for (int source : sources) {
            if (AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE) == AL10.AL_PLAYING) continue;
            AL10.alSourcei(source, AL10.AL_BUFFER, buffer);
            AL10.alSource3f(source, AL10.AL_POSITION, x, y, z);
            AL10.alSourcef(source, AL10.AL_GAIN, gain);
            AL10.alSourcef(source, AL10.AL_PITCH, pitch);
            AL10.alSourcePlay(source);
            return;
        }
    }

    public void dispose() {
        if (!enabled) return;
        for (int source : sources) AL10.alDeleteSources(source);
        AL10.alDeleteBuffers(gunshotBuffer);
        AL10.alDeleteBuffers(explosionBuffer);
        ALC10.alcMakeContextCurrent(0L);
        ALC10.alcDestroyContext(context);
        ALC10.alcCloseDevice(device);
        enabled = false;
    }
}

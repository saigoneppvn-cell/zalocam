package com.yaahua.vcam;

import android.hardware.Camera;
import android.media.AudioRecord;
import android.media.audiofx.AudioEffect;
import android.media.audiofx.AcousticEchoCanceler;
import android.media.audiofx.AutomaticGainControl;
import android.media.audiofx.NoiseSuppressor;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaRecorder;
import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.os.Environment;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class MicrophoneHandler {

    private static volatile byte[] cachedAudioData = null;
    private static volatile String cachedAudioPath = null;
    private static int cachedAudioPos = 0;
    private static boolean audioLoadInProgress = false;
    private static String audioLoadRequestedKey = null;
    private static long lastPcmImportAttemptMs = 0;

    /**
     * Align the injected PCM cursor with a newly started video playback session.
     * This is called only when the camera/video pipeline starts a fresh playback,
     * not from AudioRecord.startRecording(), which may be re-entered mid-call.
     */
    public static void resetPcmCursorForNewVideoSession(String source) {
        try {
            String mode = HookGuards.getConfig().getString(
                    ConfigManager.KEY_MIC_HOOK_MODE, ConfigManager.MIC_MODE_MUTE);
            if (!ConfigManager.MIC_MODE_VIDEO_SYNC.equals(mode)) return;
            synchronized (MicrophoneHandler.class) {
                cachedAudioPos = 0;
                XposedBridge.log("【VCAM】PCM cursor reset for new video session source="
                        + source + " pcmReady=" + (cachedAudioData != null && cachedAudioData.length > 0)
                        + " bytes=" + (cachedAudioData == null ? 0 : cachedAudioData.length));
            }
        } catch (Throwable t) {
            XposedBridge.log("【VCAM】PCM session reset failed safely: " + t);
        }
    }

    // AudioRecord ByteBuffer overloads may delegate to one another on Android.
    // Process only the outermost read so one WebRTC frame consumes PCM exactly once.
    private static final ThreadLocal<Integer> byteBufferReadDepth = new ThreadLocal<>();

    // Throttled diagnostics: one log on first call, then every 100 calls per overload.
    private static int byteRead3LogCount = 0;
    private static int byteRead4LogCount = 0;
    private static int shortRead3LogCount = 0;
    private static int shortRead4LogCount = 0;
    private static int byteBufferRead2LogCount = 0;
    private static int byteBufferRead3LogCount = 0;
    private static volatile boolean audioEffectsBypassLogged = false;

    public static void init(final XC_LoadPackage.LoadPackageParam lpparam) {
        // Hook AudioRecord.read — 拦截音频读取，实现静音/替换
        hookAudioRecordRead(lpparam);

        // Hook MediaRecorder.setAudioSource — 检测录音行为
        hookMediaRecorderSetAudioSource(lpparam);

        // Hook MediaRecorder.setCamera — 检测录像行为
        hookMediaRecorderSetCamera(lpparam);
        hookWebRtcAudioEffects();
        hookSelectedVideoForAudioPredecode();
    }

    private static boolean isVideoAudioInjectionEnabled() {
        try {
            if (!HookGuards.getConfig().getBoolean(ConfigManager.KEY_ENABLE_MIC_HOOK, false)) return false;
            String mode = HookGuards.getConfig().getString(
                    ConfigManager.KEY_MIC_HOOK_MODE, ConfigManager.MIC_MODE_MUTE);
            return ConfigManager.MIC_MODE_REPLACE.equals(mode)
                    || ConfigManager.MIC_MODE_VIDEO_SYNC.equals(mode);
        } catch (Throwable ignored) {
            return false;
        }
    }

    // Hook the existing video-source materialization point. HookMain calls
    // HookGuards.getVideoFile() after startup and whenever the selected media changes.
    // Decode only after that method has returned a ready private copy; do not touch its
    // return value or any camera/player state.
    private static void hookSelectedVideoForAudioPredecode() {
        try {
            XposedHelpers.findAndHookMethod(HookGuards.class, "getVideoFile", new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!isVideoAudioInjectionEnabled()) return;
                    String mode;
                    try {
                        mode = HookGuards.getConfig().getString(
                                ConfigManager.KEY_MIC_HOOK_MODE, ConfigManager.MIC_MODE_MUTE);
                    } catch (Throwable ignored) {
                        return;
                    }
                    if (!ConfigManager.MIC_MODE_VIDEO_SYNC.equals(mode)) return;
                    Object result = param.getResult();
                    if (result instanceof File && ((File) result).isFile()) {
                        requestAudioDataIfNeeded((File) result);
                    }
                }
            });
            XposedBridge.log("【VCAM】Selected-video PCM predecode hook installed");
        } catch (Throwable t) {
            XposedBridge.log("【VCAM】Selected-video PCM predecode hook unavailable: " + t);
        }
    }

    // Injected media is already prepared audio. Disable only Android's platform
    // AEC/AGC/NS effects for this injection mode so they do not pump, suppress,
    // or reshape the synthetic signal before WebRTC sends it.
    private static void hookWebRtcAudioEffects() {
        try {
            XposedHelpers.findAndHookMethod(AudioEffect.class, "setEnabled", boolean.class,
                    new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!Boolean.TRUE.equals(param.args[0]) || !isVideoAudioInjectionEnabled()) return;
                    Object effect = param.thisObject;
                    if (effect instanceof AcousticEchoCanceler
                            || effect instanceof AutomaticGainControl
                            || effect instanceof NoiseSuppressor) {
                        param.args[0] = false;
                        if (!audioEffectsBypassLogged) {
                            audioEffectsBypassLogged = true;
                            XposedBridge.log("【VCAM】Platform WebRTC AEC/AGC/NS bypassed for injected PCM");
                        }
                    }
                }
            });
            XposedBridge.log("【VCAM】Platform audio-effect guard installed");
        } catch (Throwable t) {
            XposedBridge.log("【VCAM】Platform audio-effect guard unavailable: " + t);
        }
    }

    // ======================== AudioRecord.read ========================
    private static void hookAudioRecordRead(final XC_LoadPackage.LoadPackageParam lpparam) {
        int installed = 0;

        // AudioRecord.read(byte[], int, int) — chữ ký chuẩn.
        try {
            XposedHelpers.findAndHookMethod(AudioRecord.class, "read",
                    byte[].class, int.class, int.class, createByteArrayReadHook());
            installed++;
        } catch (NoSuchMethodError e) {
            XposedBridge.log("【VCAM】Bỏ qua AudioRecord.read(byte[], int, int): " + e);
        } catch (Throwable t) {
            XposedBridge.log("【VCAM】Không thể hook AudioRecord.read(byte[], int, int), bỏ qua: " + t);
        }

        // API 23+: read(byte[], int, int, int). Không có trên Android cũ thì bỏ qua.
        try {
            XposedHelpers.findAndHookMethod(AudioRecord.class, "read",
                    byte[].class, int.class, int.class, int.class, createByteArrayReadHook());
            installed++;
        } catch (NoSuchMethodError e) {
            XposedBridge.log("【VCAM】AudioRecord.read(byte[], int, int, int) không khả dụng, bỏ qua");
        } catch (Throwable t) {
            XposedBridge.log("【VCAM】Không thể hook AudioRecord.read(byte[], int, int, int), bỏ qua: " + t);
        }

        // AudioRecord.read(short[], int, int).
        try {
            XposedHelpers.findAndHookMethod(AudioRecord.class, "read",
                    short[].class, int.class, int.class, createShortArrayReadHook());
            installed++;
        } catch (NoSuchMethodError e) {
            XposedBridge.log("【VCAM】Bỏ qua AudioRecord.read(short[], int, int): " + e);
        } catch (Throwable t) {
            XposedBridge.log("【VCAM】Không thể hook AudioRecord.read(short[], int, int), bỏ qua: " + t);
        }

        // API 23+: read(short[], int, int, int).
        try {
            XposedHelpers.findAndHookMethod(AudioRecord.class, "read",
                    short[].class, int.class, int.class, int.class, createShortArrayReadHook());
            installed++;
        } catch (NoSuchMethodError e) {
            XposedBridge.log("【VCAM】AudioRecord.read(short[], int, int, int) không khả dụng, bỏ qua");
        } catch (Throwable t) {
            XposedBridge.log("【VCAM】Không thể hook AudioRecord.read(short[], int, int, int), bỏ qua: " + t);
        }

        // ByteBuffer read(ByteBuffer, int) — API có hỗ trợ thì đăng ký độc lập.
        try {
            XposedHelpers.findAndHookMethod(AudioRecord.class, "read",
                    ByteBuffer.class, int.class, createByteBufferReadHook());
            installed++;
        } catch (NoSuchMethodError e) {
            XposedBridge.log("【VCAM】AudioRecord.read(ByteBuffer, int) không khả dụng, bỏ qua");
        } catch (Throwable t) {
            XposedBridge.log("【VCAM】Không thể hook AudioRecord.read(ByteBuffer, int), bỏ qua: " + t);
        }

        // Một số phiên bản Android cung cấp thêm overload có readMode.
        try {
            XposedHelpers.findAndHookMethod(AudioRecord.class, "read",
                    ByteBuffer.class, int.class, int.class, createByteBufferReadHook());
            installed++;
        } catch (NoSuchMethodError e) {
            XposedBridge.log("【VCAM】AudioRecord.read(ByteBuffer, int, int) không khả dụng, bỏ qua");
        } catch (Throwable t) {
            XposedBridge.log("【VCAM】Không thể hook AudioRecord.read(ByteBuffer, int, int), bỏ qua: " + t);
        }

        if (installed > 0) {
            XposedBridge.log("【VCAM】Microphone AudioRecord Hook 已安装: " + installed + " overload(s)");
        } else {
            XposedBridge.log("【VCAM】Không có overload AudioRecord.read phù hợp; bỏ qua hook microphone an toàn");
        }
    }

    private static void logAudioRecordRead(String overload, int offset, int size, int capacity, boolean hasAudio) {
        try {
            int count;
            synchronized (MicrophoneHandler.class) {
                if ("byte[]/3".equals(overload)) count = ++byteRead3LogCount;
                else if ("byte[]/4".equals(overload)) count = ++byteRead4LogCount;
                else if ("short[]/3".equals(overload)) count = ++shortRead3LogCount;
                else if ("short[]/4".equals(overload)) count = ++shortRead4LogCount;
                else if ("ByteBuffer/2".equals(overload)) count = ++byteBufferRead2LogCount;
                else count = ++byteBufferRead3LogCount;
            }
            if (count == 1 || count % 100 == 0) {
                XposedBridge.log("【VCAM】AudioRecord.read " + overload
                        + " call=" + count + " offset=" + offset + " size=" + size + " capacity=" + capacity
                        + " audioData=" + (hasAudio ? "yes" : "no"));
            }
        } catch (Throwable ignored) {
            // Diagnostic logging must never affect the hooked application.
        }
    }

    private static XC_MethodHook createByteBufferReadHook() {
        return new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                Integer currentDepth = byteBufferReadDepth.get();
                int depth = currentDepth == null ? 0 : currentDepth;
                param.setObjectExtra("vcam_bb_nested_read", depth > 0);
                byteBufferReadDepth.set(depth + 1);
                try {
                    ByteBuffer buffer = (ByteBuffer) param.args[0];
                    int requested = (Integer) param.args[1];
                    int posBefore = buffer != null ? buffer.position() : -1;
                    int remBefore = buffer != null ? buffer.remaining() : 0;
                    param.setObjectExtra("vcam_bb_buffer", buffer);
                    param.setObjectExtra("vcam_bb_requested", requested);
                    param.setObjectExtra("vcam_bb_pos", posBefore);
                    param.setObjectExtra("vcam_bb_remaining", remBefore);
                    param.setObjectExtra("vcam_bb_direct", buffer != null && buffer.isDirect());
                } catch (Throwable t) {
                    XposedBridge.log("【VCAM】AudioRecord ByteBuffer before-hook bỏ qua lỗi: " + t);
                }
            }

            @Override
            protected void afterHookedMethod(MethodHookParam param) {
                Integer currentDepth = byteBufferReadDepth.get();
                int depth = currentDepth == null ? 0 : currentDepth;
                byteBufferReadDepth.set(Math.max(0, depth - 1));
                // If this read was invoked from another ByteBuffer overload, let the outer
                // invocation perform the sole PCM replacement and advance the shared cursor.
                if (Boolean.TRUE.equals(param.getObjectExtra("vcam_bb_nested_read"))) return;
                try {
                    ByteBuffer buffer = (ByteBuffer) param.getObjectExtra("vcam_bb_buffer");
                    int requested = param.getObjectExtra("vcam_bb_requested") instanceof Integer
                            ? (Integer) param.getObjectExtra("vcam_bb_requested") : 0;
                    int posBefore = param.getObjectExtra("vcam_bb_pos") instanceof Integer
                            ? (Integer) param.getObjectExtra("vcam_bb_pos") : -1;
                    int remBefore = param.getObjectExtra("vcam_bb_remaining") instanceof Integer
                            ? (Integer) param.getObjectExtra("vcam_bb_remaining") : 0;
                    boolean isDirect = Boolean.TRUE.equals(param.getObjectExtra("vcam_bb_direct"));
                    int result = -1;
                    int written = 0;
                    int peakSample = 0;

                    if (!param.hasThrowable() && param.getResult() instanceof Number) {
                        result = ((Number) param.getResult()).intValue();
                    }

                    if (buffer != null && result > 0 && posBefore >= 0
                            && HookGuards.getConfig().getBoolean(ConfigManager.KEY_ENABLE_MIC_HOOK, false)) {
                        int safeLimit = Math.min(result, Math.min(requested, remBefore));
                        int currentLimit = buffer.limit();
                        if (posBefore <= currentLimit && safeLimit > 0
                                && safeLimit <= currentLimit - posBefore) {
                            String mode = HookGuards.getConfig().getString(
                                    ConfigManager.KEY_MIC_HOOK_MODE, ConfigManager.MIC_MODE_MUTE);
                            ByteBuffer target = buffer.duplicate();
                            target.position(posBefore);
                            target.limit(posBefore + safeLimit);

                            if (ConfigManager.MIC_MODE_MUTE.equals(mode)) {
                                while (target.hasRemaining()) target.put((byte) 0);
                                written = safeLimit;
                            } else if (ConfigManager.MIC_MODE_REPLACE.equals(mode)
                                    || ConfigManager.MIC_MODE_VIDEO_SYNC.equals(mode)) {
                                requestAudioDataIfNeeded();
                                // Overwrite every byte returned by AudioRecord so physical-mic samples never leak.
                                while (target.hasRemaining()) target.put((byte) 0);
                                synchronized (MicrophoneHandler.class) {
                                    byte[] audio = cachedAudioData;
                                    if (audio != null && audio.length > 0) {
                                        target.position(posBefore);
                                        target.limit(posBefore + safeLimit);
                                        int remaining = safeLimit;
                                        while (remaining > 0) {
                                            if (cachedAudioPos >= audio.length) cachedAudioPos = 0;
                                            int copyLen = Math.min(remaining, audio.length - cachedAudioPos);
                                            target.put(audio, cachedAudioPos, copyLen);
                                            cachedAudioPos += copyLen;
                                            remaining -= copyLen;
                                        }
                                    }
                                }
                                written = safeLimit;
                            }

                            if (written > 0) {
                                ByteBuffer verify = buffer.duplicate();
                                verify.position(posBefore);
                                verify.limit(posBefore + written);
                                while (verify.remaining() >= 2) {
                                    int b1 = verify.get() & 0xFF;
                                    int b2 = verify.get() & 0xFF;
                                    int sample = java.nio.ByteOrder.nativeOrder() == java.nio.ByteOrder.LITTLE_ENDIAN
                                            ? (short) ((b2 << 8) | b1) : (short) ((b1 << 8) | b2);
                                    peakSample = Math.max(peakSample, Math.abs(sample));
                                }
                            }
                        }
                    }

                    logByteBufferReadDiagnostic("ByteBuffer/" + param.args.length,
                            isDirect, posBefore, remBefore, written, peakSample, result,
                            cachedAudioData != null && cachedAudioData.length > 0);
                } catch (Throwable t) {
                    XposedBridge.log("【VCAM】AudioRecord ByteBuffer callback bỏ qua lỗi: " + t);
                }
            }
        };
    }

    private static void logByteBufferReadDiagnostic(String overload, boolean isDirect,
            int posBefore, int remBefore, int written, int peakSample, int result, boolean hasAudio) {
        try {
            int count;
            synchronized (MicrophoneHandler.class) {
                if ("ByteBuffer/2".equals(overload)) count = ++byteBufferRead2LogCount;
                else count = ++byteBufferRead3LogCount;
            }
            if (count == 1 || count % 100 == 0) {
                XposedBridge.log("【VCAM】AudioRecord.read " + overload
                        + " call=" + count + " direct=" + isDirect
                        + " posBefore=" + posBefore + " remBefore=" + remBefore
                        + " written=" + written + " peakSample=" + peakSample
                        + " result=" + result + " audioData=" + (hasAudio ? "yes" : "no"));
            }
        } catch (Throwable ignored) {
            // Diagnostic logging must never affect the hooked application.
        }
    }

    private static XC_MethodHook createByteArrayReadHook() {
        return new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (!HookGuards.getConfig().getBoolean(ConfigManager.KEY_ENABLE_MIC_HOOK, false)) return;
                    byte[] buffer = (byte[]) param.args[0];
                    int offset = (Integer) param.args[1];
                    int size = (Integer) param.args[2];
                    logAudioRecordRead("byte[]/" + param.args.length, offset, size, buffer != null ? buffer.length : 0,
                            cachedAudioData != null && cachedAudioData.length > 0);
                    if (buffer == null || offset < 0 || size < 0 || offset > buffer.length
                            || size > buffer.length - offset) return;

                    String mode = HookGuards.getConfig().getString(
                            ConfigManager.KEY_MIC_HOOK_MODE, ConfigManager.MIC_MODE_MUTE);
                    if (ConfigManager.MIC_MODE_MUTE.equals(mode)) {
                        Arrays.fill(buffer, offset, offset + size, (byte) 0);
                        param.setResult(size);
                    } else if (ConfigManager.MIC_MODE_REPLACE.equals(mode)
                            || ConfigManager.MIC_MODE_VIDEO_SYNC.equals(mode)) {
                        requestAudioDataIfNeeded();
                        // Silence physical microphone while the video PCM cache is not ready.
                        Arrays.fill(buffer, offset, offset + size, (byte) 0);
                        synchronized (MicrophoneHandler.class) {
                            byte[] audio = cachedAudioData;
                            if (audio != null && audio.length > 0) {
                                int remaining = size;
                                int destination = offset;
                                while (remaining > 0) {
                                    if (cachedAudioPos >= audio.length) cachedAudioPos = 0;
                                    int copyLen = Math.min(remaining, audio.length - cachedAudioPos);
                                    System.arraycopy(audio, cachedAudioPos, buffer, destination, copyLen);
                                    cachedAudioPos += copyLen;
                                    destination += copyLen;
                                    remaining -= copyLen;
                                }
                            }
                        }
                        // Keep AudioRecord's read length unchanged; output is video PCM or silence only.
                        param.setResult(size);
                    }
                } catch (Throwable t) {
                    XposedBridge.log("【VCAM】AudioRecord byte[] callback bỏ qua lỗi: " + t);
                }
            }
        };
    }

    private static XC_MethodHook createShortArrayReadHook() {
        return new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (!HookGuards.getConfig().getBoolean(ConfigManager.KEY_ENABLE_MIC_HOOK, false)) return;
                    short[] buffer = (short[]) param.args[0];
                    int offset = (Integer) param.args[1];
                    int size = (Integer) param.args[2];
                    logAudioRecordRead("short[]/" + param.args.length, offset, size, buffer != null ? buffer.length : 0,
                            cachedAudioData != null && cachedAudioData.length > 0);
                    if (buffer == null || offset < 0 || size < 0 || offset > buffer.length
                            || size > buffer.length - offset) return;

                    String mode = HookGuards.getConfig().getString(
                            ConfigManager.KEY_MIC_HOOK_MODE, ConfigManager.MIC_MODE_MUTE);
                    if (ConfigManager.MIC_MODE_MUTE.equals(mode)) {
                        Arrays.fill(buffer, offset, offset + size, (short) 0);
                        param.setResult(size);
                    } else if (ConfigManager.MIC_MODE_REPLACE.equals(mode)
                            || ConfigManager.MIC_MODE_VIDEO_SYNC.equals(mode)) {
                        requestAudioDataIfNeeded();
                        // Silence physical microphone while the video PCM cache is not ready.
                        Arrays.fill(buffer, offset, offset + size, (short) 0);
                        synchronized (MicrophoneHandler.class) {
                            byte[] audio = cachedAudioData;
                            if (audio != null && audio.length >= 2) {
                                for (int i = 0; i < size; i++) {
                                    if (cachedAudioPos + 1 >= audio.length) cachedAudioPos = 0;
                                    buffer[offset + i] = (short) (
                                            ((audio[cachedAudioPos + 1] & 0xFF) << 8)
                                                    | (audio[cachedAudioPos] & 0xFF));
                                    cachedAudioPos += 2;
                                }
                            }
                        }
                        // Keep AudioRecord's read length unchanged; output is video PCM or silence only.
                        param.setResult(size);
                    }
                } catch (Throwable t) {
                    XposedBridge.log("【VCAM】AudioRecord short[] callback bỏ qua lỗi: " + t);
                }
            }
        };
    }

    // Schedule decoding off the WebRTC AudioRecord callback thread.
    private static void requestAudioDataIfNeeded() {
        requestAudioDataIfNeeded(null);
    }

    private static void requestAudioDataIfNeeded(File preparedVideoSource) {
        try {
            if (!HookGuards.getConfig().getBoolean(ConfigManager.KEY_ENABLE_MIC_HOOK, false)) return;
            String mode = HookGuards.getConfig().getString(
                    ConfigManager.KEY_MIC_HOOK_MODE, ConfigManager.MIC_MODE_MUTE);
            if (ConfigManager.MIC_MODE_VIDEO_SYNC.equals(mode)) {
                requestPredecodedVideoPcmFromZaloCam();
                return;
            }
            final File source;
            String selectedAudio = HookGuards.getConfig().getString(
                        ConfigManager.KEY_SELECTED_AUDIO, null);
                File selected = (selectedAudio != null && !selectedAudio.trim().isEmpty())
                        ? new File(ConfigManager.DEFAULT_CONFIG_DIR, selectedAudio)
                        : new File(ConfigManager.DEFAULT_CONFIG_DIR, "Mic.mp3");
                if (!selected.isFile()) {
                    File dir = new File(ConfigManager.DEFAULT_CONFIG_DIR);
                    File[] files = dir.listFiles((d, name) -> {
                        String lower = name.toLowerCase(java.util.Locale.ROOT);
                        return lower.endsWith(".mp3") || lower.endsWith(".wav")
                                || lower.endsWith(".aac") || lower.endsWith(".m4a")
                                || lower.endsWith(".ogg") || lower.endsWith(".flac");
                    });
                    if (files != null && files.length > 0) selected = files[0];
                }
                source = selected;

            if (source == null || !source.isFile()) {
                XposedBridge.log("【VCAM】Audio source missing; physical microphone suppressed with silence");
                return;
            }
            final String path = source.getAbsolutePath();
            final String key = mode + "|" + path + "|" + source.length() + "|" + source.lastModified();
            synchronized (MicrophoneHandler.class) {
                if (key.equals(audioLoadRequestedKey)
                        && (audioLoadInProgress || (cachedAudioData != null && cachedAudioData.length > 0))) {
                    return;
                }
                if (key.equals(audioLoadRequestedKey) && !audioLoadInProgress
                        && (cachedAudioData == null || cachedAudioData.length == 0)) {
                    return; // Do not repeatedly decode a failed source on every audio callback.
                }
                audioLoadRequestedKey = key;
                audioLoadInProgress = true;
                // Do not leak the previous source while a new source is being decoded.
                cachedAudioPath = null;
                cachedAudioData = null;
                cachedAudioPos = 0;
            }

            Thread loader = new Thread(() -> {
                byte[] decoded = null;
                try {
                    XposedBridge.log("【VCAM】Audio background load start mode=" + mode + " source=" + path
                            + " trigger=video_source_ready target=16000Hz_mono_pcm16");
                    decoded = decodeAudioToPcm16kMono(path);
                    if (decoded != null && decoded.length > 0) {
                        logCachedAudioState("BACKGROUND_DECODE_OK", mode, path, decoded);
                    } else {
                        XposedBridge.log("【VCAM】Audio background load failed; replacement output remains silent: " + path);
                    }
                } catch (Throwable t) {
                    XposedBridge.log("【VCAM】Audio background loader failed safely: " + t);
                } finally {
                    synchronized (MicrophoneHandler.class) {
                        // A stale decode must never overwrite a newer selected source.
                        if (key.equals(audioLoadRequestedKey)) {
                            cachedAudioPath = path;
                            cachedAudioData = decoded != null && decoded.length > 0 ? decoded : null;
                            cachedAudioPos = 0;
                            audioLoadInProgress = false;
                        }
                    }
                    if (decoded != null && decoded.length > 0) {
                        XposedBridge.log("【VCAM】Audio background publish keyCurrent="
                                + key.equals(audioLoadRequestedKey) + " bytes=" + decoded.length
                                + " peakSample=" + calculatePcmPeak(decoded));
                    }
                }
            }, "VCAM-AudioDecode");
            loader.setDaemon(true);
            loader.start();
        } catch (Throwable t) {
            XposedBridge.log("【VCAM】requestAudioDataIfNeeded failed safely: " + t);
        }
    }

    // Import PCM prepared by ZaloCam. This only transfers bytes; it never decodes or
    // resamples on the WebRTC AudioRecord callback.
    private static void requestPredecodedVideoPcmFromZaloCam() {
        try {
            String selectedPath = HookGuards.getConfig().getString(
                    ConfigManager.KEY_SELECTED_VIDEO, null);
            if (selectedPath == null || selectedPath.trim().isEmpty()) return;
            File selectedVideo = new File(selectedPath);
            if (!selectedVideo.isFile()) {
                selectedVideo = new File(ConfigManager.DEFAULT_CONFIG_DIR, selectedPath);
            }
            if (!selectedVideo.isFile()) return;

            final String selectedVideoPath = selectedVideo.getAbsolutePath();
            final String selectedVideoName = selectedVideo.getName();
            final long selectedVideoLength = selectedVideo.length();
            final long selectedVideoModified = selectedVideo.lastModified();
            final String cacheName = selectedVideoName + "." + selectedVideoLength
                    + "." + selectedVideoModified + ".pcm16k";
            final String key = "video_sync_pcm|" + selectedVideoPath
                    + "|" + selectedVideoLength + "|" + selectedVideoModified;
            synchronized (MicrophoneHandler.class) {
                if (key.equals(audioLoadRequestedKey)
                        && (audioLoadInProgress || (cachedAudioData != null && cachedAudioData.length > 0))) return;
                if (!key.equals(audioLoadRequestedKey)) {
                    audioLoadRequestedKey = key;
                    audioLoadInProgress = false;
                    cachedAudioPath = null;
                    cachedAudioData = null;
                    cachedAudioPos = 0;
                }
                long now = android.os.SystemClock.elapsedRealtime();
                if (now - lastPcmImportAttemptMs < 750) return;
                lastPcmImportAttemptMs = now;
                audioLoadInProgress = true;
            }

            Thread loader = new Thread(() -> {
                byte[] imported = null;
                try {
                    Class<?> activityThread = XposedHelpers.findClass("android.app.ActivityThread", null);
                    Object appObject = XposedHelpers.callStaticMethod(activityThread, "currentApplication");
                    if (!(appObject instanceof Context)) throw new IllegalStateException("Zalo context unavailable");
                    Context context = (Context) appObject;
                    Uri uri = IpcContract.URI_PCM.buildUpon().appendPath(cacheName).build();
                    try (ParcelFileDescriptor descriptor =
                                 context.getContentResolver().openFileDescriptor(uri, "r")) {
                        if (descriptor == null) throw new java.io.IOException("PCM provider returned no descriptor");
                        try (FileInputStream input = new FileInputStream(descriptor.getFileDescriptor());
                             ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                            byte[] buffer = new byte[32768];
                            int count;
                            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
                            imported = output.toByteArray();
                        }
                    }
                    if (imported == null || imported.length < 2 || (imported.length & 1) != 0) {
                        throw new java.io.IOException("Invalid PCM payload");
                    }
                    XposedBridge.log("【VCAM】ZaloCam PCM received bytes=" + imported.length
                            + " source=" + selectedVideoName);
                } catch (Throwable t) {
                    XposedBridge.log("【VCAM】ZaloCam PCM import failed: " + t);
                } finally {
                    synchronized (MicrophoneHandler.class) {
                        if (key.equals(audioLoadRequestedKey)) {
                            if (imported != null && imported.length >= 2 && (imported.length & 1) == 0) {
                                cachedAudioPath = selectedVideoPath;
                                cachedAudioData = imported;
                                cachedAudioPos = 0;
                            } else {
                                audioLoadRequestedKey = null;
                            }
                            audioLoadInProgress = false;
                        }
                    }
                }
            }, "VCAM-PcmImport");
            loader.setDaemon(true);
            loader.start();
        } catch (Throwable t) {
            XposedBridge.log("【VCAM】Predecoded PCM request failed safely: " + t);
        }
    }

    // Decode a media audio track and normalize it to WebRTC's 16 kHz, mono, signed PCM16.
    private static byte[] decodeAudioToPcm16kMono(String sourcePath) {
        MediaExtractor extractor = null;
        MediaCodec decoder = null;
        java.io.ByteArrayOutputStream pcm = new java.io.ByteArrayOutputStream();
        boolean inputEos = false;
        boolean outputEos = false;
        int outputSampleRate = 0;
        int outputChannels = 0;
        int outputPcmEncoding = 2; // AudioFormat.ENCODING_PCM_16BIT
        try {
            extractor = new MediaExtractor();
            extractor.setDataSource(sourcePath);

            int audioTrack = -1;
            MediaFormat audioFormat = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat trackFormat = extractor.getTrackFormat(i);
                String mime = trackFormat.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    audioTrack = i;
                    audioFormat = trackFormat;
                    break;
                }
            }
            if (audioTrack < 0 || audioFormat == null) {
                XposedBridge.log("【VCAM】No audio track in source: " + sourcePath);
                return null;
            }

            outputSampleRate = audioFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)
                    ? audioFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 0;
            outputChannels = audioFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)
                    ? audioFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 0;

            String mime = audioFormat.getString(MediaFormat.KEY_MIME);
            extractor.selectTrack(audioTrack);
            decoder = MediaCodec.createDecoderByType(mime);
            decoder.configure(audioFormat, null, null, 0);
            decoder.start();

            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            while (!outputEos) {
                if (!inputEos) {
                    int inputIndex = decoder.dequeueInputBuffer(10000);
                    if (inputIndex >= 0) {
                        ByteBuffer inputBuffer = decoder.getInputBuffer(inputIndex);
                        if (inputBuffer == null) {
                            decoder.queueInputBuffer(inputIndex, 0, 0, 0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputEos = true;
                        } else {
                            inputBuffer.clear();
                            int sampleSize = extractor.readSampleData(inputBuffer, 0);
                            if (sampleSize < 0) {
                                decoder.queueInputBuffer(inputIndex, 0, 0, 0,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                                inputEos = true;
                            } else {
                                long pts = extractor.getSampleTime();
                                decoder.queueInputBuffer(inputIndex, 0, sampleSize, Math.max(0, pts), 0);
                                extractor.advance();
                            }
                        }
                    }
                }

                int outputIndex = decoder.dequeueOutputBuffer(info, 10000);
                if (outputIndex >= 0) {
                    ByteBuffer outputBuffer = decoder.getOutputBuffer(outputIndex);
                    if (outputBuffer != null && info.size > 0) {
                        int outputStart = Math.max(0, info.offset);
                        int outputEnd = Math.min(outputBuffer.capacity(), outputStart + info.size);
                        if (outputEnd > outputStart) {
                            ByteBuffer chunk = outputBuffer.duplicate();
                            chunk.position(outputStart);
                            chunk.limit(outputEnd);
                            byte[] bytes = new byte[chunk.remaining()];
                            chunk.get(bytes);
                            pcm.write(bytes, 0, bytes.length);
                        }
                    }
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputEos = true;
                    decoder.releaseOutputBuffer(outputIndex, false);
                } else if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat out = decoder.getOutputFormat();
                    if (out.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        outputSampleRate = out.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    }
                    if (out.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        outputChannels = out.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                    }
                    if (out.containsKey("pcm-encoding")) outputPcmEncoding = out.getInteger("pcm-encoding");
                    XposedBridge.log("【VCAM】Decoded PCM format: " + out);
                }
            }

            byte[] decoded = pcm.toByteArray();
            byte[] normalized = convertTo16kMonoPcm16(decoded, outputSampleRate, outputChannels, outputPcmEncoding);
            XposedBridge.log("【VCAM】PCM decode complete source=" + sourcePath
                    + " sourceBytes=" + decoded.length
                    + " sourceRate=" + outputSampleRate
                    + " sourceChannels=" + outputChannels
                    + " pcmEncoding=" + outputPcmEncoding
                    + " inputNearClipSamples=" + calculatePcmNearClipCount(decoded, outputPcmEncoding)
                    + " outputBytes=" + (normalized == null ? 0 : normalized.length)
                    + " outputRate=16000 outputChannels=1 peakSample=" + calculatePcmPeak(normalized));
            return normalized;
        } catch (Throwable t) {
            XposedBridge.log("【VCAM】PCM decode failed source=" + sourcePath + ": " + t);
            return null;
        } finally {
            try {
                if (decoder != null) {
                    try { decoder.stop(); } catch (Throwable ignored) {}
                    try { decoder.release(); } catch (Throwable ignored) {}
                }
            } catch (Throwable ignored) {}
            try {
                if (extractor != null) extractor.release();
            } catch (Throwable ignored) {}
        }
    }

    // Supports decoder PCM16, PCM8 and PCM float output; downmixes then linearly resamples.
    private static byte[] convertTo16kMonoPcm16(byte[] input, int sampleRate, int channels, int encoding) {
        try {
            if (input == null || input.length == 0 || sampleRate <= 0 || channels <= 0) return null;
            int bytesPerSample = encoding == 4 ? 4 : (encoding == 3 ? 1 : 2);
            int frameSize = bytesPerSample * channels;
            int frames = input.length / frameSize;
            if (frames <= 0) return null;

            short[] mono = new short[frames];
            for (int frame = 0; frame < frames; frame++) {
                double sum = 0;
                int base = frame * frameSize;
                for (int channel = 0; channel < channels; channel++) {
                    int offset = base + channel * bytesPerSample;
                    double sample;
                    if (encoding == 4) {
                        int bits = (input[offset] & 0xFF) | ((input[offset + 1] & 0xFF) << 8)
                                | ((input[offset + 2] & 0xFF) << 16) | (input[offset + 3] << 24);
                        sample = Float.intBitsToFloat(bits);
                        if (Double.isNaN(sample) || Double.isInfinite(sample)) sample = 0;
                        sample = Math.max(-1.0, Math.min(1.0, sample)) * 32767.0;
                    } else if (encoding == 3) {
                        sample = ((input[offset] & 0xFF) - 128) << 8;
                    } else {
                        sample = (short) (((input[offset + 1] & 0xFF) << 8) | (input[offset] & 0xFF));
                    }
                    sum += sample;
                }
                mono[frame] = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, Math.round(sum / channels)));
            }

            int outputFrames = Math.max(1, (int) (((long) frames * 16000L) / sampleRate));
            byte[] output = new byte[outputFrames * 2];

            // Polyphase windowed-sinc resampling: coefficients are calculated once per
            // fractional phase, not for every output sample. This removes the expensive
            // per-sample sin/cos work that was delaying the first audio frame.
            double rateRatio = Math.min(1.0, 16000.0 / sampleRate);
            double cutoff = 0.5 * rateRatio * 0.94;
            int radius = Math.min(48, Math.max(16, (int) Math.ceil(12.0 / rateRatio)));
            int tapCount = radius * 2;
            final int phaseCount = 256;
            double[][] coefficients = new double[phaseCount][tapCount];

            for (int phase = 0; phase < phaseCount; phase++) {
                double fraction = (double) phase / phaseCount;
                double sum = 0.0;
                for (int tap = 0; tap < tapCount; tap++) {
                    int offset = tap - radius + 1;
                    double distance = fraction - offset;
                    if (Math.abs(distance) >= radius) continue;
                    double window = 0.5 + 0.5 * Math.cos(Math.PI * distance / radius);
                    double scaledDistance = 2.0 * cutoff * distance;
                    double sinc = Math.abs(scaledDistance) < 1.0e-9
                            ? 1.0
                            : Math.sin(Math.PI * scaledDistance) / (Math.PI * scaledDistance);
                    double weight = (2.0 * cutoff) * sinc * window;
                    coefficients[phase][tap] = weight;
                    sum += weight;
                }
                if (Math.abs(sum) > 1.0e-12) {
                    for (int tap = 0; tap < tapCount; tap++) coefficients[phase][tap] /= sum;
                }
            }

            for (int i = 0; i < outputFrames; i++) {
                double sourcePosition = ((double) i * sampleRate) / 16000.0;
                int center = (int) sourcePosition;
                double fraction = sourcePosition - center;
                int phase = (int) Math.round(fraction * phaseCount);
                if (phase >= phaseCount) {
                    phase = 0;
                    center++;
                }

                double weightedSum = 0.0;
                for (int tap = 0; tap < tapCount; tap++) {
                    int sourceIndex = center + tap - radius + 1;
                    sourceIndex = Math.max(0, Math.min(frames - 1, sourceIndex));
                    weightedSum += mono[sourceIndex] * coefficients[phase][tap];
                }

                int sample = (int) Math.round(weightedSum);
                // Soft-knee peak control leaves headroom for WebRTC's downstream processing.
                double normalized = Math.abs(sample) / 32768.0;
                double limited = 0.88 * Math.tanh(normalized / 0.88) / Math.tanh(1.0 / 0.88);
                sample = (int) Math.round(Math.copySign(limited * 32768.0, sample));
                sample = Math.max(-29490, Math.min(29490, sample));
                output[i * 2] = (byte) (sample & 0xFF);
                output[i * 2 + 1] = (byte) ((sample >> 8) & 0xFF);
            }
            return output;
        } catch (Throwable t) {
            XposedBridge.log("【VCAM】PCM resample/downmix failed safely: " + t);
            return null;
        }
    }

    private static long calculatePcmNearClipCount(byte[] data, int encoding) {
        try {
            if (data == null) return 0;
            int bytesPerSample = encoding == 4 ? 4 : (encoding == 3 ? 1 : 2);
            long count = 0;
            for (int i = 0; i + bytesPerSample <= data.length; i += bytesPerSample) {
                double value;
                if (encoding == 4) {
                    int bits = (data[i] & 0xFF) | ((data[i + 1] & 0xFF) << 8)
                            | ((data[i + 2] & 0xFF) << 16) | (data[i + 3] << 24);
                    value = Math.abs(Float.intBitsToFloat(bits));
                    if (value >= 0.995) count++;
                } else if (encoding == 3) {
                    if (Math.abs((data[i] & 0xFF) - 128) >= 126) count++;
                } else {
                    int value16 = (short) (((data[i + 1] & 0xFF) << 8) | (data[i] & 0xFF));
                    if (Math.abs(value16) >= 32700) count++;
                }
            }
            return count;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static int calculatePcmPeak(byte[] data) {
        try {
            if (data == null) return 0;
            int peak = 0;
            for (int i = 0; i + 1 < data.length; i += 2) {
                int sample = (short) (((data[i + 1] & 0xFF) << 8) | (data[i] & 0xFF));
                peak = Math.max(peak, Math.abs(sample));
            }
            return peak;
        } catch (Throwable ignored) {
            return 0;
        }
    }

    private static void logCachedAudioState(String event, String mode, String source, byte[] data) {
        try {
            XposedBridge.log("【VCAM】Audio cache " + event
                    + " mode=" + mode
                    + " source=" + source
                    + " bytes=" + (data == null ? 0 : data.length)
                    + " peakSample=" + calculatePcmPeak(data)
                    + " readPos=" + cachedAudioPos);
        } catch (Throwable ignored) {
            // Diagnostics must never affect audio callbacks.
        }
    }

    // ======================== MediaRecorder.setAudioSource ========================
    private static void hookMediaRecorderSetAudioSource(final XC_LoadPackage.LoadPackageParam lpparam) {
        try {
            XposedHelpers.findAndHookMethod(MediaRecorder.class, "setAudioSource",
                    int.class, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                    if (!HookGuards.getConfig().getBoolean(ConfigManager.KEY_ENABLE_MIC_HOOK, false)) return;
                    XposedBridge.log("【VCAM】MediaRecorder.setAudioSource: " + param.args[0]);
                }
            });
        } catch (Throwable e) {
            XposedBridge.log("【VCAM】MediaRecorder.setAudioSource Hook 失败: " + e);
        }
    }

    // ======================== MediaRecorder.setCamera（保留原有逻辑）=======================
    private static void hookMediaRecorderSetCamera(final XC_LoadPackage.LoadPackageParam lpparam) {
        XposedHelpers.findAndHookMethod("android.media.MediaRecorder", lpparam.classLoader,
                "setCamera", Camera.class, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                super.beforeHookedMethod(param);
                SharedState.need_to_show_toast = HookGuards.shouldShowToast();
                XposedBridge.log("【VCAM】[record]" + lpparam.packageName);
                if (SharedState.toast_content != null && SharedState.need_to_show_toast) {
                    try {
                        Toast.makeText(SharedState.toast_content,
                                "应用：" + lpparam.appInfo.name + "(" + lpparam.packageName + ")" +
                                "触发了录像，但目前无法拦截", Toast.LENGTH_SHORT).show();
                    } catch (Exception ee) {
                        XposedBridge.log("【VCAM】[toast]" + Arrays.toString(ee.getStackTrace()));
                    }
                }
            }
        });
    }
}
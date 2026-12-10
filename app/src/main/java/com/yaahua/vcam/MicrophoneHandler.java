package com.yaahua.vcam;

import android.hardware.Camera;
import android.media.AudioRecord;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaRecorder;
import android.os.Environment;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.nio.ByteBuffer;
import java.util.Arrays;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class MicrophoneHandler {

    private static byte[] cachedAudioData = null;
    private static String cachedAudioPath = null;
    private static int cachedAudioPos = 0;

    // Throttled diagnostics: one log on first call, then every 100 calls per overload.
    private static int byteRead3LogCount = 0;
    private static int byteRead4LogCount = 0;
    private static int shortRead3LogCount = 0;
    private static int shortRead4LogCount = 0;
    private static int byteBufferRead2LogCount = 0;
    private static int byteBufferRead3LogCount = 0;

    public static void init(final XC_LoadPackage.LoadPackageParam lpparam) {
        // Hook AudioRecord.read — 拦截音频读取，实现静音/替换
        hookAudioRecordRead(lpparam);

        // Hook MediaRecorder.setAudioSource — 检测录音行为
        hookMediaRecorderSetAudioSource(lpparam);

        // Hook MediaRecorder.setCamera — 检测录像行为
        hookMediaRecorderSetCamera(lpparam);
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
                                loadAudioDataIfNeeded();
                                if (cachedAudioData != null && cachedAudioData.length > 0) {
                                    if (cachedAudioPos >= cachedAudioData.length) cachedAudioPos = 0;
                                    int copyLen = Math.min(safeLimit, cachedAudioData.length - cachedAudioPos);
                                    if (copyLen <= 0) {
                                        cachedAudioPos = 0;
                                        copyLen = Math.min(safeLimit, cachedAudioData.length);
                                    }
                                    if (copyLen > 0) {
                                        target.put(cachedAudioData, cachedAudioPos, copyLen);
                                        cachedAudioPos += copyLen;
                                        written = copyLen;
                                    }
                                }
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
                        loadAudioDataIfNeeded();
                        if (cachedAudioData != null && cachedAudioData.length > 0) {
                            if (cachedAudioPos >= cachedAudioData.length) cachedAudioPos = 0;
                            int copyLen = Math.min(size, cachedAudioData.length - cachedAudioPos);
                            System.arraycopy(cachedAudioData, cachedAudioPos, buffer, offset, copyLen);
                            cachedAudioPos += copyLen;
                            param.setResult(copyLen);
                        }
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
                        loadAudioDataIfNeeded();
                        if (cachedAudioData != null && cachedAudioData.length >= 2) {
                            int remaining = (cachedAudioData.length - cachedAudioPos) / 2;
                            if (remaining <= 0) {
                                cachedAudioPos = 0;
                                remaining = cachedAudioData.length / 2;
                            }
                            int copyLen = Math.min(size, remaining);
                            for (int i = 0; i < copyLen; i++) {
                                int idx = cachedAudioPos + i * 2;
                                buffer[offset + i] = (short) (
                                        ((cachedAudioData[idx + 1] & 0xFF) << 8)
                                                | (cachedAudioData[idx] & 0xFF));
                            }
                            cachedAudioPos += copyLen * 2;
                            param.setResult(copyLen);
                        }
                    }
                } catch (Throwable t) {
                    XposedBridge.log("【VCAM】AudioRecord short[] callback bỏ qua lỗi: " + t);
                }
            }
        };
    }

    private static void loadAudioDataIfNeeded() {
        try {
            String mode = HookGuards.getConfig().getString(
                    ConfigManager.KEY_MIC_HOOK_MODE, ConfigManager.MIC_MODE_MUTE);
            if (ConfigManager.MIC_MODE_VIDEO_SYNC.equals(mode)) {
                XposedBridge.log("【VCAM】Audio source mode=VIDEO_SYNC");
                loadAudioFromVideo();
                return;
            }

            String selectedAudio = HookGuards.getConfig().getString(
                    ConfigManager.KEY_SELECTED_AUDIO, null);
            String audioPath = (selectedAudio != null && !selectedAudio.trim().isEmpty())
                    ? new File(ConfigManager.DEFAULT_CONFIG_DIR, selectedAudio).getAbsolutePath()
                    : ConfigManager.DEFAULT_CONFIG_DIR + "Mic.mp3";

            if (audioPath.equals(cachedAudioPath) && cachedAudioData != null
                    && cachedAudioData.length > 0) {
                logCachedAudioState("CACHE_HIT", mode, audioPath, cachedAudioData);
                return;
            }

            File audioFile = new File(audioPath);
            if (!audioFile.isFile()) {
                File dir = new File(ConfigManager.DEFAULT_CONFIG_DIR);
                File[] files = dir.listFiles((d, name) -> {
                    String lower = name.toLowerCase(java.util.Locale.ROOT);
                    return lower.endsWith(".mp3") || lower.endsWith(".wav")
                            || lower.endsWith(".aac") || lower.endsWith(".m4a")
                            || lower.endsWith(".ogg") || lower.endsWith(".flac");
                });
                if (files != null && files.length > 0) {
                    audioFile = files[0];
                    audioPath = audioFile.getAbsolutePath();
                }
            }

            cachedAudioPath = audioPath;
            cachedAudioPos = 0;
            cachedAudioData = null;

            XposedBridge.log("【VCAM】Audio load start mode=" + mode + " source=" + audioPath);
            if (!audioFile.isFile()) {
                XposedBridge.log("【VCAM】Audio source missing/not-file: " + audioPath);
                return;
            }

            cachedAudioData = decodeAudioToPcm(audioFile.getAbsolutePath());
            if (cachedAudioData == null || cachedAudioData.length == 0) {
                cachedAudioData = null;
                XposedBridge.log("【VCAM】Audio decode produced no PCM; source rejected (no compressed-byte fallback): "
                        + audioPath);
                return;
            }
            cachedAudioPos = 0;
            logCachedAudioState("LOAD_OK", mode, audioPath, cachedAudioData);
        } catch (Throwable t) {
            cachedAudioData = null;
            cachedAudioPos = 0;
            XposedBridge.log("【VCAM】loadAudioDataIfNeeded failed safely: " + t);
        }
    }

    // Decode the selected compressed audio file to raw PCM before AudioRecord hooks consume it.
    private static byte[] decodeAudioToPcm(String sourcePath) {
        MediaExtractor extractor = null;
        MediaCodec decoder = null;
        java.io.ByteArrayOutputStream pcm = new java.io.ByteArrayOutputStream();
        boolean inputEos = false;
        boolean outputEos = false;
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
                                long presentationTimeUs = extractor.getSampleTime();
                                decoder.queueInputBuffer(inputIndex, 0, sampleSize,
                                        Math.max(0, presentationTimeUs), 0);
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
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputEos = true;
                    }
                    decoder.releaseOutputBuffer(outputIndex, false);
                } else if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat outputFormat = decoder.getOutputFormat();
                    XposedBridge.log("【VCAM】Decoded PCM format: " + outputFormat);
                }
            }

            byte[] result = pcm.toByteArray();
            XposedBridge.log("【VCAM】PCM decode complete source=" + sourcePath
                    + " bytes=" + result.length + " peakSample=" + calculatePcmPeak(result));
            return result.length > 0 ? result : null;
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

    // Decode video_sync audio using the same PCM path; never feed compressed MP3/AAC bytes as PCM.
    private static void loadAudioFromVideo() {
        try {
            File videoFile = HookGuards.getVideoFile();
            if (videoFile == null || !videoFile.isFile()) {
                cachedAudioData = null;
                cachedAudioPos = 0;
                cachedAudioPath = null;
                XposedBridge.log("【VCAM】VIDEO_SYNC source video missing; no PCM loaded");
                return;
            }

            String videoPath = videoFile.getAbsolutePath();
            if (videoPath.equals(cachedAudioPath) && cachedAudioData != null
                    && cachedAudioData.length > 0) {
                logCachedAudioState("VIDEO_CACHE_HIT", ConfigManager.MIC_MODE_VIDEO_SYNC,
                        videoPath, cachedAudioData);
                return;
            }

            cachedAudioPath = videoPath;
            cachedAudioPos = 0;
            cachedAudioData = null;
            XposedBridge.log("【VCAM】VIDEO_SYNC audio decode start source=" + videoPath);
            cachedAudioData = decodeAudioToPcm(videoPath);
            if (cachedAudioData == null || cachedAudioData.length == 0) {
                cachedAudioData = null;
                XposedBridge.log("【VCAM】VIDEO_SYNC found no decodable PCM audio track: " + videoPath);
                return;
            }
            cachedAudioPos = 0;
            logCachedAudioState("VIDEO_LOAD_OK", ConfigManager.MIC_MODE_VIDEO_SYNC,
                    videoPath, cachedAudioData);
        } catch (Throwable t) {
            cachedAudioData = null;
            cachedAudioPos = 0;
            XposedBridge.log("【VCAM】loadAudioFromVideo failed safely: " + t);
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
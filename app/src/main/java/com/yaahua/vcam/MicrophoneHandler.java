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
        String mode = HookGuards.getConfig().getString(ConfigManager.KEY_MIC_HOOK_MODE, ConfigManager.MIC_MODE_MUTE);

        // video_sync 模式：从视频提取音频轨道
        if (ConfigManager.MIC_MODE_VIDEO_SYNC.equals(mode)) {
            loadAudioFromVideo();
            return;
        }

        String selectedAudio = HookGuards.getConfig().getString(ConfigManager.KEY_SELECTED_AUDIO, null);
        String audioPath = (selectedAudio != null && !selectedAudio.isEmpty())
                ? new File(ConfigManager.DEFAULT_CONFIG_DIR, selectedAudio).getAbsolutePath()
                : ConfigManager.DEFAULT_CONFIG_DIR + "Mic.mp3";

        if (audioPath.equals(cachedAudioPath) && cachedAudioData != null) return;
        cachedAudioPath = audioPath;
        cachedAudioPos = 0;

        try {
            File audioFile = new File(audioPath);
            if (!audioFile.exists()) {
                // 尝试找目录中的任一音频文件
                File dir = new File(ConfigManager.DEFAULT_CONFIG_DIR);
                File[] files = dir.listFiles((d, name) -> {
                    String lower = name.toLowerCase();
                    return lower.endsWith(".mp3") || lower.endsWith(".wav") || lower.endsWith(".aac")
                            || lower.endsWith(".m4a") || lower.endsWith(".ogg") || lower.endsWith(".flac");
                });
                if (files != null && files.length > 0) {
                    audioFile = files[0];
                    cachedAudioPath = audioFile.getAbsolutePath();
                } else {
                    cachedAudioData = null;
                    return;
                }
            }

            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            try (FileInputStream fis = new FileInputStream(audioFile)) {
                byte[] buf = new byte[4096];
                int read;
                while ((read = fis.read(buf)) != -1) {
                    bos.write(buf, 0, read);
                }
            }
            cachedAudioData = bos.toByteArray();
            XposedBridge.log("【VCAM】麦克风音频已加载: " + cachedAudioPath + " (" + cachedAudioData.length + " bytes)");
        } catch (Exception e) {
            XposedBridge.log("【VCAM】加载麦克风音频失败: " + e);
            cachedAudioData = null;
        }
    }

    // 从当前视频文件提取音频轨道（video_sync 模式）
    private static void loadAudioFromVideo() {
        try {
            java.io.File videoFile = HookGuards.getVideoFile();
            if (videoFile == null || !videoFile.exists()) {
                cachedAudioData = null;
                return;
            }
            String videoPath = videoFile.getAbsolutePath();
            if (videoPath.equals(cachedAudioPath) && cachedAudioData != null) return;
            cachedAudioPath = videoPath;
            cachedAudioPos = 0;

            MediaExtractor extractor = new MediaExtractor();
            extractor.setDataSource(videoPath);

            // 查找音频轨道
            int audioTrack = -1;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat fmt = extractor.getTrackFormat(i);
                String mime = fmt.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    audioTrack = i;
                    break;
                }
            }
            if (audioTrack < 0) {
                extractor.release();
                cachedAudioData = null;
                XposedBridge.log("【VCAM】视频无音频轨道，video_sync 回退到静音");
                return;
            }

            extractor.selectTrack(audioTrack);
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            java.nio.ByteBuffer buf = java.nio.ByteBuffer.allocate(65536);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

            // 尝试用 MediaCodec 解码音频为 PCM
            MediaFormat fmt = extractor.getTrackFormat(audioTrack);
            String mime = fmt.getString(MediaFormat.KEY_MIME);
            MediaCodec decoder = null;
            boolean sawOutputEOS = false;

            try {
                decoder = MediaCodec.createDecoderByType(mime);
                decoder.configure(fmt, null, null, 0);
                decoder.start();

                while (!sawOutputEOS) {
                    int inIdx = decoder.dequeueInputBuffer(10000);
                    if (inIdx >= 0) {
                        java.nio.ByteBuffer inBuf = decoder.getInputBuffer(inIdx);
                        int sampleSize = extractor.readSampleData(inBuf, 0);
                        if (sampleSize < 0) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        } else {
                            long pts = extractor.getSampleTime();
                            decoder.queueInputBuffer(inIdx, 0, sampleSize, pts, 0);
                            extractor.advance();
                        }
                    }
                    int outIdx = decoder.dequeueOutputBuffer(info, 10000);
                    if (outIdx >= 0) {
                        if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            sawOutputEOS = true;
                        }
                        if (info.size > 0) {
                            java.nio.ByteBuffer outBuf = decoder.getOutputBuffer(outIdx);
                            byte[] chunk = new byte[info.size];
                            outBuf.get(chunk);
                            bos.write(chunk);
                        }
                        decoder.releaseOutputBuffer(outIdx, false);
                    }
                }
            } catch (Exception e) {
                XposedBridge.log("【VCAM】音频解码失败，尝试直接提取原始数据: " + e);
                // 回退：直接读取原始压缩数据
                extractor.seekTo(0, 0);
                while (true) {
                    buf.clear();
                    int n = extractor.readSampleData(buf, 0);
                    if (n < 0) break;
                    byte[] chunk = new byte[n];
                    buf.position(0);
                    buf.get(chunk);
                    bos.write(chunk);
                    extractor.advance();
                }
            }

            if (decoder != null) {
                decoder.stop();
                decoder.release();
            }
            extractor.release();

            cachedAudioData = bos.toByteArray();
            XposedBridge.log("【VCAM】video_sync 音频已提取: " + cachedAudioData.length + " bytes");
        } catch (Exception e) {
            XposedBridge.log("【VCAM】video_sync 提取音频失败: " + e);
            cachedAudioData = null;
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
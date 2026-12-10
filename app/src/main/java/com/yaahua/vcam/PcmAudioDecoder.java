package com.yaahua.vcam;

import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.util.Log;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.ByteBuffer;

/** App-side predecoder; decoding and PCM normalization match the Build 15 implementation. */
public final class PcmAudioDecoder {
    private PcmAudioDecoder() {}
    public static String getCacheFileName(File source) {
        return source.getName() + "." + source.length() + "." + source.lastModified() + ".pcm16k";
    }

    public static byte[] decodeAudioToPcm16kMono(String sourcePath) {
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
                Log.d("PcmAudioDecoder", "【VCAM】No audio track in source: " + sourcePath);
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
                    Log.d("PcmAudioDecoder", "【VCAM】Decoded PCM format: " + out);
                }
            }

            byte[] decoded = pcm.toByteArray();
            byte[] normalized = convertTo16kMonoPcm16(decoded, outputSampleRate, outputChannels, outputPcmEncoding);
            Log.d("PcmAudioDecoder", "【VCAM】PCM decode complete source=" + sourcePath
                    + " sourceBytes=" + decoded.length
                    + " sourceRate=" + outputSampleRate
                    + " sourceChannels=" + outputChannels
                    + " pcmEncoding=" + outputPcmEncoding
                    + " inputNearClipSamples=" + calculatePcmNearClipCount(decoded, outputPcmEncoding)
                    + " outputBytes=" + (normalized == null ? 0 : normalized.length)
                    + " outputRate=16000 outputChannels=1 peakSample=" + calculatePcmPeak(normalized));
            return normalized;
        } catch (Throwable t) {
            Log.d("PcmAudioDecoder", "【VCAM】PCM decode failed source=" + sourcePath + ": " + t);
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
            Log.d("PcmAudioDecoder", "【VCAM】PCM resample/downmix failed safely: " + t);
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


}
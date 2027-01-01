package fr.dartist.supergallery;

import android.content.Context;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;

import java.io.FileDescriptor;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Recadrage vidéo réel (0.5.0) : réencodage H.264 via MediaCodec
 * (décodeur -> recadrage/rotation YUV logiciel borné -> encodeur),
 * son AAC copié sans réencodage quand il est conservé. Coupe à
 * l'image près dans la zone choisie, vitesse par PTS de sortie.
 * Annulation coopérative ; l'appelant supprime la sortie partielle.
 */
public final class VideoTranscoder {
    public interface Progress {
        void onProgress(int percent);
    }

    public static final class CancelledException extends Exception {
    }

    public static final class Result {
        public final int width;
        public final int height;
        public final long frames;
        public final boolean audioKept;

        Result(int width, int height, long frames, boolean audioKept) {
            this.width = width;
            this.height = height;
            this.frames = frames;
            this.audioKept = audioKept;
        }
    }

    private VideoTranscoder() {
    }

    public static Result transcode(Context context, Uri source,
                                   FileDescriptor destination,
                                   long startMs, long endMs, double speed,
                                   boolean keepAudio, int totalRotation,
                                   float cropRatio,
                                   AtomicBoolean cancelRequested,
                                   Progress progress) throws Exception {
        MediaExtractor extractor = new MediaExtractor();
        MediaExtractor audioExtractor = null;
        MediaCodec decoder = null;
        MediaCodec encoder = null;
        MediaMuxer muxer = null;
        boolean muxerStarted = false;
        try {
            extractor.setDataSource(context, source, null);
            int videoTrack = -1;
            int audioTrack = -1;
            MediaFormat videoFormat = null;
            MediaFormat audioFormat = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat format = extractor.getTrackFormat(i);
                String mime = format.getString(MediaFormat.KEY_MIME);
                if (mime == null) continue;
                if (videoTrack < 0 && mime.startsWith("video/")) {
                    videoTrack = i;
                    videoFormat = format;
                } else if (audioTrack < 0 && mime.startsWith("audio/")) {
                    audioTrack = i;
                    audioFormat = format;
                }
            }
            if (videoTrack < 0 || videoFormat == null) {
                throw new IllegalStateException("Aucune piste vidéo lisible");
            }
            int codedW = videoFormat.getInteger(MediaFormat.KEY_WIDTH);
            int codedH = videoFormat.getInteger(MediaFormat.KEY_HEIGHT);
            int rotation = VideoCropLogic.normalizeRotation(totalRotation);
            int[] display = VideoCropLogic.displaySize(codedW, codedH, rotation);
            int[] crop = VideoCropLogic.cropRect(display[0], display[1], cropRatio);
            if (crop == null) {
                throw new IllegalStateException("Recadrage impossible pour ce format");
            }
            int[] outSize = VideoCropLogic.outputSize(crop[2], crop[3],
                    VideoCropLogic.MAX_LONG_EDGE);
            if (outSize == null) {
                throw new IllegalStateException("Taille de sortie invalide");
            }
            int fps = 30;
            if (videoFormat.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                int value = videoFormat.getInteger(MediaFormat.KEY_FRAME_RATE);
                if (value > 0) fps = Math.min(value, 60);
            }
            int sourceBitrate = videoFormat.containsKey(MediaFormat.KEY_BIT_RATE)
                    ? videoFormat.getInteger(MediaFormat.KEY_BIT_RATE) : 0;

            boolean useAudio = keepAudio && audioTrack >= 0 && audioFormat != null
                    && "audio/mp4a-latm".equals(
                    audioFormat.getString(MediaFormat.KEY_MIME));

            extractor.selectTrack(videoTrack);
            long startUs = startMs * 1000L;
            long endUs = endMs * 1000L;
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);

            if (useAudio) {
                audioExtractor = new MediaExtractor();
                audioExtractor.setDataSource(context, source, null);
                audioExtractor.selectTrack(audioTrack);
                audioExtractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            }

            String videoMime = videoFormat.getString(MediaFormat.KEY_MIME);
            decoder = MediaCodec.createDecoderByType(videoMime);
            MediaFormat decoderFormat = MediaFormat.createVideoFormat(
                    videoMime, codedW, codedH);
            copyCodecData(videoFormat, decoderFormat);
            decoder.configure(decoderFormat, null, null, 0);
            decoder.start();

            MediaFormat encoderFormat = MediaFormat.createVideoFormat(
                    MediaFormat.MIMETYPE_VIDEO_AVC, outSize[0], outSize[1]);
            encoderFormat.setInteger(MediaFormat.KEY_COLOR_FORMAT,
                    MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
            encoderFormat.setInteger(MediaFormat.KEY_BIT_RATE,
                    VideoCropLogic.targetBitrate(outSize[0], outSize[1], fps,
                            sourceBitrate));
            encoderFormat.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
            encoderFormat.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2);
            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            encoder.configure(encoderFormat, null, null,
                    MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();

            muxer = new MediaMuxer(destination,
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            muxer.setOrientationHint(0);

            int muxVideo = -1;
            int muxAudio = -1;
            boolean inputDone = false;
            boolean decoderDone = false;
            boolean encoderDone = false;
            long frames = 0;
            long lastOutPts = -1;
            long lastAudioPts = -1;
            int lastPercent = -1;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            ByteBuffer audioBuffer = ByteBuffer.allocate(256 * 1024);

            while (!encoderDone) {
                if (cancelRequested != null && cancelRequested.get()) {
                    throw new CancelledException();
                }
                // Alimenter le décodeur.
                if (!inputDone) {
                    int inIndex = decoder.dequeueInputBuffer(10_000);
                    if (inIndex >= 0) {
                        ByteBuffer in = decoder.getInputBuffer(inIndex);
                        int track = extractor.getSampleTrackIndex();
                        long timeUs = track >= 0 ? extractor.getSampleTime() : -1;
                        if (track < 0 || timeUs > endUs) {
                            decoder.queueInputBuffer(inIndex, 0, 0, 0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            int size = extractor.readSampleData(in, 0);
                            if (size < 0) size = 0;
                            decoder.queueInputBuffer(inIndex, 0, size, timeUs,
                                    extractor.getSampleFlags()
                                            & MediaCodec.BUFFER_FLAG_KEY_FRAME);
                            extractor.advance();
                        }
                    }
                }
                // Sorties décodeur -> recadrage -> encodeur.
                if (!decoderDone) {
                    int outIndex = decoder.dequeueOutputBuffer(info, 10_000);
                    if (outIndex >= 0) {
                        boolean eos = (info.flags
                                & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                        if (info.size > 0 && info.presentationTimeUs >= startUs
                                && info.presentationTimeUs <= endUs) {
                            Image image = decoder.getOutputImage(outIndex);
                            if (image != null) {
                                int encIndex = encoder.dequeueInputBuffer(50_000);
                                if (encIndex >= 0) {
                                    Image encImage = encoder.getInputImage(encIndex);
                                    cropRotate(image, encImage, crop, display,
                                            codedW, codedH, rotation, outSize);
                                    long pts = VideoCropLogic.outputPtsUs(
                                            info.presentationTimeUs, startUs, speed);
                                    pts = Math.max(pts, lastOutPts + 1);
                                    lastOutPts = pts;
                                    encoder.queueInputBuffer(encIndex, 0,
                                            outSize[0] * outSize[1] * 3 / 2,
                                            pts, 0);
                                    frames++;
                                    int percent = endUs > startUs
                                            ? (int) Math.min(100,
                                            (info.presentationTimeUs - startUs)
                                                    * 100 / (endUs - startUs))
                                            : 100;
                                    if (progress != null && percent != lastPercent) {
                                        lastPercent = percent;
                                        progress.onProgress(percent);
                                    }
                                }
                            }
                        }
                        decoder.releaseOutputBuffer(outIndex, false);
                        if (eos) {
                            decoderDone = true;
                            int encIndex = encoder.dequeueInputBuffer(50_000);
                            if (encIndex >= 0) {
                                encoder.queueInputBuffer(encIndex, 0, 0,
                                        Math.max(0, lastOutPts + 1),
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            }
                        }
                    }
                }
                // Sorties encodeur -> muxer (+ son aligné).
                int encOut = encoder.dequeueOutputBuffer(info, 10_000);
                if (encOut == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    muxVideo = muxer.addTrack(encoder.getOutputFormat());
                    if (useAudio) {
                        try {
                            muxAudio = muxer.addTrack(audioFormat);
                        } catch (RuntimeException e) {
                            useAudio = false;
                            muxAudio = -1;
                        }
                    }
                    muxer.start();
                    muxerStarted = true;
                } else if (encOut >= 0) {
                    boolean eos = (info.flags
                            & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    if (info.size > 0 && muxerStarted) {
                        ByteBuffer out = encoder.getOutputBuffer(encOut);
                        out.position(info.offset);
                        out.limit(info.offset + info.size);
                        muxer.writeSampleData(muxVideo, out, info);
                        if (useAudio && muxAudio >= 0) {
                            lastAudioPts = pumpAudio(audioExtractor, muxer,
                                    muxAudio, audioBuffer, startUs,
                                    startUs + info.presentationTimeUs,
                                    lastAudioPts);
                        }
                    }
                    encoder.releaseOutputBuffer(encOut, false);
                    if (eos) encoderDone = true;
                }
            }
            if (useAudio && muxAudio >= 0 && muxerStarted) {
                pumpAudio(audioExtractor, muxer, muxAudio, audioBuffer,
                        startUs, endUs, lastAudioPts);
            }
            if (frames == 0) {
                throw new IllegalStateException(
                        "Aucune image recadrable dans la zone choisie");
            }
            if (progress != null) progress.onProgress(100);
            muxer.stop();
            muxerStarted = false;
            return new Result(outSize[0], outSize[1], frames, useAudio);
        } finally {
            if (muxer != null) {
                try {
                    if (muxerStarted) muxer.stop();
                } catch (Exception ignored) {
                }
                try { muxer.release(); } catch (Exception ignored) { }
            }
            if (encoder != null) {
                try { encoder.stop(); } catch (Exception ignored) { }
                try { encoder.release(); } catch (Exception ignored) { }
            }
            if (decoder != null) {
                try { decoder.stop(); } catch (Exception ignored) { }
                try { decoder.release(); } catch (Exception ignored) { }
            }
            if (audioExtractor != null) audioExtractor.release();
            extractor.release();
        }
    }

    private static void copyCodecData(MediaFormat from, MediaFormat to) {
        for (int i = 0; i < 4; i++) {
            String key = "csd-" + i;
            if (from.containsKey(key)) {
                ByteBuffer data = from.getByteBuffer(key);
                if (data != null) to.setByteBuffer(key, data);
            }
        }
    }

    private static long pumpAudio(MediaExtractor extractor, MediaMuxer muxer,
                                  int muxAudio, ByteBuffer buffer,
                                  long startUs, long upToUs, long lastPts) {
        if (extractor == null) return lastPts;
        MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        while (true) {
            int track = extractor.getSampleTrackIndex();
            if (track < 0) break;
            long timeUs = extractor.getSampleTime();
            if (timeUs > upToUs) break;
            if (timeUs >= startUs) {
                long size = extractor.getSampleSize();
                if (size > buffer.capacity()) {
                    if (size > 4L * 1024 * 1024) break;
                    buffer = ByteBuffer.allocate((int) size);
                }
                int read = extractor.readSampleData(buffer, 0);
                if (read > 0) {
                    long pts = Math.max(timeUs - startUs, lastPts + 1);
                    lastPts = pts;
                    info.offset = 0;
                    info.size = read;
                    info.presentationTimeUs = pts;
                    info.flags = extractor.getSampleFlags()
                            & MediaCodec.BUFFER_FLAG_KEY_FRAME;
                    muxer.writeSampleData(muxAudio, buffer, info);
                }
            }
            if (!extractor.advance()) break;
        }
        return lastPts;
    }

    /**
     * Recadrage centré + rotation, échantillonnage au plus proche
     * avec mise à l'échelle vers la taille de sortie. Plans YUV420
     * flexibles des deux côtés (strides respectés).
     */
    private static void cropRotate(Image source, Image dest, int[] crop,
                                   int[] display, int codedW, int codedH,
                                   int rotation, int[] outSize) {
        Image.Plane[] srcPlanes = source.getPlanes();
        Image.Plane[] dstPlanes = dest.getPlanes();
        int outW = outSize[0];
        int outH = outSize[1];
        for (int plane = 0; plane < 3; plane++) {
            int srcW = plane == 0 ? codedW : codedW / 2;
            int srcH = plane == 0 ? codedH : codedH / 2;
            int dstW = plane == 0 ? outW : outW / 2;
            int dstH = plane == 0 ? outH : outH / 2;
            ByteBuffer src = srcPlanes[plane].getBuffer();
            ByteBuffer dst = dstPlanes[plane].getBuffer();
            int srcRowStride = srcPlanes[plane].getRowStride();
            int srcPixelStride = srcPlanes[plane].getPixelStride();
            int dstRowStride = dstPlanes[plane].getRowStride();
            int dstPixelStride = dstPlanes[plane].getPixelStride();
            int scale = plane == 0 ? 1 : 2;
            for (int y = 0; y < dstH; y++) {
                int displayY = crop[1] + (int) ((long) y * scale * crop[3] / outH);
                for (int x = 0; x < dstW; x++) {
                    int displayX = crop[0]
                            + (int) ((long) x * scale * crop[2] / outW);
                    int[] coded = VideoCropLogic.displayToCoded(
                            displayX, displayY, display[0], display[1],
                            codedW, codedH, rotation);
                    int sx = Math.min(srcW - 1, coded[0] / scale);
                    int sy = Math.min(srcH - 1, coded[1] / scale);
                    int srcIndex = sy * srcRowStride + sx * srcPixelStride;
                    int dstIndex = y * dstRowStride + x * dstPixelStride;
                    if (srcIndex < src.capacity() && dstIndex < dst.capacity()) {
                        dst.put(dstIndex, src.get(srcIndex));
                    }
                }
            }
        }
    }
}

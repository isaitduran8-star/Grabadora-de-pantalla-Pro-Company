package com.company.grabadorapantalla.pro;

import android.content.ContentValues;
import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import java.io.IOException;
import java.nio.ByteBuffer;

/** Recorta un MP4 copiando las muestras entre dos instantes, sin recodificar. */
final class Recortador {
    private Recortador() {}

    static Uri recortar(Context context, Uri origen, String nombreBase,
                        long inicioMs, long finMs) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        ParcelFileDescriptor pfdEntrada = null;
        ParcelFileDescriptor pfdSalida = null;
        MediaMuxer muxer = null;
        Uri destino = null;
        try {
            pfdEntrada = context.getContentResolver().openFileDescriptor(origen, "r");
            if (pfdEntrada == null) throw new IOException("No se pudo abrir la grabación.");
            extractor.setDataSource(pfdEntrada.getFileDescriptor());

            String nombre = nombreBase + "_recorte.mp4";
            ContentValues valores = new ContentValues();
            valores.put(MediaStore.Video.Media.DISPLAY_NAME, nombre);
            valores.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
            if (Build.VERSION.SDK_INT >= 29) {
                valores.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/Grabaciones");
                valores.put(MediaStore.Video.Media.IS_PENDING, 1);
            }
            destino = context.getContentResolver().insert(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI, valores);
            if (destino == null) throw new IOException("No se pudo crear el archivo recortado.");
            pfdSalida = context.getContentResolver().openFileDescriptor(destino, "w");
            if (pfdSalida == null) throw new IOException("No se pudo abrir el archivo recortado.");
            muxer = new MediaMuxer(pfdSalida.getFileDescriptor(),
                    MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);

            int pistas = extractor.getTrackCount();
            int[] pistaSalida = new int[pistas];
            long[] primerPts = new long[pistas];
            for (int i = 0; i < pistas; i++) {
                MediaFormat formato = extractor.getTrackFormat(i);
                extractor.selectTrack(i);
                pistaSalida[i] = muxer.addTrack(formato);
                primerPts[i] = -1;
            }
            muxer.start();

            long inicioUs = inicioMs * 1000L;
            long finUs = finMs * 1000L;
            extractor.seekTo(inicioUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            ByteBuffer buffer = ByteBuffer.allocate(1024 * 1024);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean escribioAlgo = false;
            while (true) {
                int pista = extractor.getSampleTrackIndex();
                if (pista < 0) break;
                long pts = extractor.getSampleTime();
                if (pts > finUs) break;
                int tamano = extractor.readSampleData(buffer, 0);
                if (tamano < 0) break;
                if (primerPts[pista] < 0) primerPts[pista] = pts;
                info.offset = 0;
                info.size = tamano;
                info.presentationTimeUs = Math.max(0, pts - inicioUs);
                info.flags = (extractor.getSampleFlags()
                        & MediaExtractor.SAMPLE_FLAG_SYNC) != 0
                        ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                muxer.writeSampleData(pistaSalida[pista], buffer, info);
                escribioAlgo = true;
                extractor.advance();
            }
            if (!escribioAlgo) throw new IOException("No había contenido en ese intervalo.");
            muxer.stop();

            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues listo = new ContentValues();
                listo.put(MediaStore.Video.Media.IS_PENDING, 0);
                context.getContentResolver().update(destino, listo, null, null);
            }
            return destino;
        } catch (IOException | RuntimeException e) {
            if (destino != null) {
                try { context.getContentResolver().delete(destino, null, null); }
                catch (Exception ignored) {}
            }
            if (e instanceof IOException) throw (IOException) e;
            throw new IOException(e.getMessage(), e);
        } finally {
            try { extractor.release(); } catch (Exception ignored) {}
            if (muxer != null) try { muxer.release(); } catch (Exception ignored) {}
            if (pfdEntrada != null) try { pfdEntrada.close(); } catch (Exception ignored) {}
            if (pfdSalida != null) try { pfdSalida.close(); } catch (Exception ignored) {}
        }
    }
}

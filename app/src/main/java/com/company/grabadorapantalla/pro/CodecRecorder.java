package com.company.grabadorapantalla.pro;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.media.projection.MediaProjection;
import android.os.Build;
import android.media.MediaRecorder;
import android.view.Surface;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** AVC screen video and optional microphone/device playback mixed into one AAC track. */
final class CodecRecorder {
    interface Listener { void onError(Exception e); }
    private static final int RATE=48000, CHANNELS=2, SAMPLES=1024, PCM_BYTES=SAMPLES*CHANNELS*2;
    private final Context context; private final MediaProjection projection; private final int width,height,audioMode,fps,micVolume,internalVolume,audioBitrate; private final File output; private final Listener listener;
    private final Object micLock=new Object(), playbackLock=new Object(); private volatile boolean micEnabled, internalEnabled; private final boolean internalWasSelected; private int audioBufferSize;
    private final java.util.concurrent.ArrayBlockingQueue<byte[]> micBlocks=new java.util.concurrent.ArrayBlockingQueue<>(6), playbackBlocks=new java.util.concurrent.ArrayBlockingQueue<>(6);
    private final AtomicBoolean running=new AtomicBoolean(false);
    private final AtomicBoolean paused=new AtomicBoolean(false);
    private MediaCodec video,audio; private MediaMuxer muxer; private Surface surface; private volatile AudioRecord mic; private AudioRecord playback; private Thread micReader,playbackReader;
    private int vTrack=-1,aTrack=-1; private boolean muxerStarted; private Thread thread; private long audioPts,recordingStartNs;
    private final List<Sample> pending=new ArrayList<>();
    CodecRecorder(Context c,MediaProjection p,int w,int h,int dpi,int mode,File f,int targetFps,int micGain,int internalGain,int bitrate,Listener l){context=c.getApplicationContext();projection=p;width=w;height=h;audioMode=mode;output=f;fps=targetFps;micVolume=micGain;internalVolume=internalGain;audioBitrate=bitrate;listener=l;micEnabled=mode==RecordingService.AUDIO_MIC||mode==RecordingService.AUDIO_BOTH;internalEnabled=mode==RecordingService.AUDIO_INTERNAL||mode==RecordingService.AUDIO_BOTH;internalWasSelected=mode==RecordingService.AUDIO_INTERNAL||mode==RecordingService.AUDIO_BOTH;}

    Surface prepare() throws Exception {
        MediaFormat vf=MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC,width,height);
        vf.setInteger(MediaFormat.KEY_COLOR_FORMAT,MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface);
        vf.setInteger(MediaFormat.KEY_BIT_RATE,Math.max(1_500_000,width*height*(fps/5)));vf.setInteger(MediaFormat.KEY_FRAME_RATE,fps);vf.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL,2);
        video=MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);video.configure(vf,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);surface=video.createInputSurface();video.start();
        if(audioMode!=RecordingService.AUDIO_NONE)prepareAudio();
        muxer=new MediaMuxer(output.getAbsolutePath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);return surface;
    }
    private void prepareAudio() throws Exception {
        MediaFormat af=MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC,RATE,CHANNELS);
        af.setInteger(MediaFormat.KEY_AAC_PROFILE,MediaCodecInfo.CodecProfileLevel.AACObjectLC);af.setInteger(MediaFormat.KEY_BIT_RATE,audioBitrate);af.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE,PCM_BYTES*4);
        audio=MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);audio.configure(af,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);audio.start();
        int min=AudioRecord.getMinBufferSize(RATE,AudioFormat.CHANNEL_IN_STEREO,AudioFormat.ENCODING_PCM_16BIT);
        if(min<=0)throw new IOException("El dispositivo no admite captura PCM estéreo (código "+min+").");
        audioBufferSize=Math.max(min,PCM_BYTES*8);
        if(micEnabled)enableMic();
        if(internalEnabled){
            int size=audioBufferSize;
            if(Build.VERSION.SDK_INT<29)throw new IOException("El audio interno requiere Android 10 o posterior.");
            AudioPlaybackCaptureConfiguration cfg=new AudioPlaybackCaptureConfiguration.Builder(projection)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_GAME).build();
            AudioFormat fmt=new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build();
            playback=new AudioRecord.Builder().setAudioFormat(fmt).setBufferSizeInBytes(size).setAudioPlaybackCaptureConfig(cfg).build();
            if(playback.getState()!=AudioRecord.STATE_INITIALIZED)throw new IOException("Android no pudo crear el capturador de audio interno.");playback.startRecording();
        }
    }
    void start(){recordingStartNs=System.nanoTime();running.set(true);if(audioMode!=RecordingService.AUDIO_NONE)startReader(true);if(internalEnabled)startReader(false);thread=new Thread(this::encodeLoop,"ScreenRecorder-encoder");thread.start();}
    boolean isMicEnabled(){return micEnabled;}
    void setMicEnabled(boolean enabled)throws IOException{if(micEnabled==enabled)return;if(enabled){boolean exclusive=audioMode==RecordingService.AUDIO_INTERNAL;if(exclusive)setInternalEnabled(false);try{synchronized(micLock){prepareMic();micBlocks.clear();if(!paused.get())startMic();micEnabled=true;}}catch(IOException e){if(exclusive)try{setInternalEnabled(true);}catch(IOException ignored){}throw e;}}else{synchronized(micLock){micEnabled=false;micBlocks.clear();AudioRecord r=mic;if(r!=null&&r.getRecordingState()==AudioRecord.RECORDSTATE_RECORDING){try{r.stop();}catch(Exception e){throw new IOException("No se pudo apagar el micrófono.",e);}}}if(audioMode==RecordingService.AUDIO_INTERNAL)setInternalEnabled(true);}}
    private void setInternalEnabled(boolean enabled)throws IOException{synchronized(playbackLock){if(internalEnabled==enabled)return;internalEnabled=enabled;playbackBlocks.clear();if(playback==null)return;try{if(enabled&&!paused.get()){if(playback.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)playback.startRecording();}else if(!enabled&&playback.getRecordingState()==AudioRecord.RECORDSTATE_RECORDING)playback.stop();}catch(Exception e){internalEnabled=!enabled;throw new IOException(enabled?"No se pudo reanudar el audio interno.":"No se pudo silenciar el audio interno.",e);}}}
    private void prepareMic()throws IOException{synchronized(micLock){if(mic==null){mic=new AudioRecord(MediaRecorder.AudioSource.MIC,RATE,AudioFormat.CHANNEL_IN_STEREO,AudioFormat.ENCODING_PCM_16BIT,audioBufferSize);if(mic.getState()!=AudioRecord.STATE_INITIALIZED){mic.release();mic=null;throw new IOException("No se pudo abrir el micrófono en PCM estéreo.");}}}}
    private void enableMic()throws IOException{synchronized(micLock){prepareMic();startMic();micEnabled=true;}}
    private void startMic()throws IOException{try{if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)mic.startRecording();if(mic.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IOException("Android no inició el micrófono.");}catch(Exception e){if(e instanceof IOException)throw (IOException)e;throw new IOException("No se pudo activar el micrófono.",e);}}
    private void startReader(boolean microphone){Thread t=new Thread(()->readBlocks(microphone),microphone?"ScreenRecorder-mic-reader":"ScreenRecorder-playback-reader");if(microphone)micReader=t;else playbackReader=t;t.start();}
    private void readBlocks(boolean microphone){byte[] buffer=new byte[PCM_BYTES];while(running.get()){if(paused.get()||(microphone?!micEnabled:!internalEnabled)){try{Thread.sleep(10);}catch(InterruptedException e){Thread.currentThread().interrupt();break;}continue;}AudioRecord source=microphone?mic:playback;if(source==null||source.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING){try{Thread.sleep(5);}catch(InterruptedException e){Thread.currentThread().interrupt();break;}continue;}Arrays.fill(buffer,(byte)0);int n;if(microphone){synchronized(micLock){if(!micEnabled||mic==null)continue;n=mic.read(buffer,0,buffer.length,AudioRecord.READ_BLOCKING);}}else{synchronized(playbackLock){if(!internalEnabled||playback==null)continue;n=playback.read(buffer,0,buffer.length,AudioRecord.READ_BLOCKING);}}if(n<0){try{Thread.sleep(5);}catch(InterruptedException e){Thread.currentThread().interrupt();break;}continue;}if(n<buffer.length)Arrays.fill(buffer,n,buffer.length,(byte)0);byte[] block=buffer.clone();java.util.concurrent.ArrayBlockingQueue<byte[]> q=microphone?micBlocks:playbackBlocks;if(!q.offer(block)){q.poll();q.offer(block);}}}
    private byte[] nextBlock(java.util.concurrent.ArrayBlockingQueue<byte[]> q){try{byte[] b=q.poll(80,java.util.concurrent.TimeUnit.MILLISECONDS);return b==null?new byte[PCM_BYTES]:b;}catch(InterruptedException e){Thread.currentThread().interrupt();return new byte[PCM_BYTES];}}
    private void encodeLoop(){
        try{
            byte[] m=new byte[PCM_BYTES],p=new byte[PCM_BYTES],mixed=new byte[PCM_BYTES];MediaCodec.BufferInfo vi=new MediaCodec.BufferInfo(),ai=new MediaCodec.BufferInfo();
            while(running.get()){
                drain(video,vi,true,0);
                if(paused.get()){if(audio!=null)drain(audio,ai,false,0);Thread.sleep(20);continue;}
                if(audio!=null){
                    if(micEnabled){byte[] block=nextBlock(micBlocks);System.arraycopy(block,0,m,0,PCM_BYTES);}else Arrays.fill(m,(byte)0);
                    if(internalEnabled){byte[] block=nextBlock(playbackBlocks);System.arraycopy(block,0,p,0,PCM_BYTES);}else Arrays.fill(p,(byte)0);
                    mix(m,p,mixed,PCM_BYTES,micEnabled,internalEnabled);queueAudio(mixed,PCM_BYTES,vi,ai);
                    drain(audio,ai,false,0);
                    if(!micEnabled&&!internalEnabled)Thread.sleep(21);
                }else Thread.sleep(5);
            }
            if(audio!=null){int ix=audio.dequeueInputBuffer(10000);if(ix>=0)audio.queueInputBuffer(ix,0,0,audioPts,MediaCodec.BUFFER_FLAG_END_OF_STREAM);}
            video.signalEndOfInputStream();if(audio!=null)drainToEos(audio,ai,false);drainToEos(video,vi,true);
            if(muxerStarted)muxer.stop();
        }catch(Exception e){if(listener!=null)listener.onError(e);}finally{release();}
    }
    private void mix(byte[] m,byte[] p,byte[] out,int length,boolean useMic,boolean useInternal){
        for(int i=0;i+1<length;i+=2){int a=(short)((m[i]&255)|(m[i+1]<<8)),b=(short)((p[i]&255)|(p[i+1]<<8));int micSample=useMic?(a*micVolume)/100:0, internalSample=useInternal?(b*internalVolume)/100:0;int v=micSample+internalSample;if(v>32767)v=32767;if(v< -32768)v=-32768;out[i]=(byte)v;out[i+1]=(byte)(v>>8);}
    }
    private void queueAudio(byte[] pcm,int length,MediaCodec.BufferInfo videoInfo,MediaCodec.BufferInfo audioInfo)throws IOException{long deadline=System.nanoTime()+2_000_000_000L;int ix=-1;while(running.get()&&!paused.get()&&System.nanoTime()<deadline){ix=audio.dequeueInputBuffer(10_000);if(ix>=0)break;drain(audio,audioInfo,false,0);drain(video,videoInfo,true,0);}if(ix<0){if(!running.get()||paused.get())return;throw new IOException("El codificador AAC no liberó un búfer de entrada durante 2 segundos; posible bloqueo del códec del dispositivo.");}ByteBuffer b=audio.getInputBuffer(ix);if(b==null)throw new IOException("No se pudo acceder al búfer de audio.");b.clear();b.put(pcm,0,length);long pts=audioPts;audioPts+=((long)(length/(CHANNELS*2))*1_000_000L)/RATE;audio.queueInputBuffer(ix,0,length,pts,0);}
    private void drainToEos(MediaCodec c,MediaCodec.BufferInfo info,boolean isVideo){boolean eos=false;while(!eos)eos=drain(c,info,isVideo,10000);}
    private boolean drain(MediaCodec c,MediaCodec.BufferInfo info,boolean isVideo,long timeout){
        boolean eos=false;
        while(true){int ix=c.dequeueOutputBuffer(info,timeout);if(ix==MediaCodec.INFO_TRY_AGAIN_LATER)return eos;
            if(ix==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){int track=muxer.addTrack(c.getOutputFormat());if(isVideo)vTrack=track;else aTrack=track;startMuxerIfReady();continue;}
            if(ix>=0){ByteBuffer buf=c.getOutputBuffer(ix);if(buf!=null&&info.size>0){buf.position(info.offset);buf.limit(info.offset+info.size);if(muxerStarted)muxer.writeSampleData(isVideo?vTrack:aTrack,buf,info);else{ByteBuffer copy=ByteBuffer.allocate(info.size);copy.put(buf);copy.flip();pending.add(new Sample(isVideo,copy,info));}}eos=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;c.releaseOutputBuffer(ix,false);if(eos)return true;}
        }
    }
    private void startMuxerIfReady(){if(vTrack>=0&&(audio==null||aTrack>=0)&&!muxerStarted){muxer.start();muxerStarted=true;for(Sample s:pending)muxer.writeSampleData(s.video?vTrack:aTrack,s.data,s.info);pending.clear();}}
    private void release(){running.set(false);synchronized(micLock){if(mic!=null){try{if(mic.getRecordingState()==AudioRecord.RECORDSTATE_RECORDING)mic.stop();}catch(Exception ignored){}}}if(playback!=null){try{if(playback.getRecordingState()==AudioRecord.RECORDSTATE_RECORDING)playback.stop();}catch(Exception ignored){}}joinReader(micReader);joinReader(playbackReader);synchronized(micLock){if(mic!=null){try{mic.release();}catch(Exception ignored){}mic=null;micEnabled=false;}}if(playback!=null){try{playback.release();}catch(Exception ignored){}playback=null;}try{if(video!=null){video.stop();video.release();}}catch(Exception ignored){}try{if(audio!=null){audio.stop();audio.release();}}catch(Exception ignored){}try{if(muxer!=null)muxer.release();}catch(Exception ignored){}if(surface!=null){surface.release();surface=null;}}
    private void joinReader(Thread t){if(t!=null&&t!=Thread.currentThread()){try{t.join(500);}catch(InterruptedException e){Thread.currentThread().interrupt();}}}
    Surface getSurface(){return surface;}
    void pause() throws IOException {if(!running.get()||!paused.compareAndSet(false,true))return;micBlocks.clear();playbackBlocks.clear();synchronized(micLock){if(micEnabled)pauseRecord(mic);}pauseRecord(playback);}
    private void pauseRecord(AudioRecord r){if(r!=null){try{r.stop();}catch(Exception ignored){}}}
    void resume() throws IOException {if(!running.get()||!paused.compareAndSet(true,false))return;micBlocks.clear();playbackBlocks.clear();synchronized(micLock){if(micEnabled)resumeRecord(mic);}if(internalEnabled)resumeRecord(playback);}
    private void resumeRecord(AudioRecord r)throws IOException{if(r!=null){try{r.startRecording();if(r.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IOException("AudioRecord no reanudó la captura.");}catch(Exception e){paused.set(true);throw new IOException("No se pudo reanudar la captura de audio.",e);}}}
    void stop(){paused.set(false);running.set(false);if(thread!=null&&Thread.currentThread()!=thread){try{thread.join(12000);if(thread.isAlive())throw new IllegalStateException("El codificador no terminó a tiempo.");}catch(InterruptedException e){Thread.currentThread().interrupt();}}}
    private static final class Sample{final boolean video;final ByteBuffer data;final MediaCodec.BufferInfo info;Sample(boolean v,ByteBuffer d,MediaCodec.BufferInfo i){video=v;data=d;info=new MediaCodec.BufferInfo();info.set(0,i.size,i.presentationTimeUs,i.flags);}}
}

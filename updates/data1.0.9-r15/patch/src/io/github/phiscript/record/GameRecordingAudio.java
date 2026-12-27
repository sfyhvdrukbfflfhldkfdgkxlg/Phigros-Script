package io.github.phiscript.record;

import android.Manifest;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioPlaybackCaptureConfiguration;
import android.media.AudioRecord;
import android.media.AudioTimestamp;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.media.projection.MediaProjection;
import android.os.Build;
import android.os.SystemClock;
import android.provider.MediaStore;
import io.github.phiscript.RuntimeState;
import io.github.phiscript.input.TouchService;
import static io.github.phiscript.root.UiDesign.words;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** The game UID's playback is captured with the screen session's projection. No microphone input. */
final class GameRecordingAudio {
    private int sampleRate=48000;
    private boolean tryAlternate;
    private final Context context;
    private final long videoEpochNs;
    private final Thread worker;
    private volatile boolean stopping,abandoned;
    private File temporary;
    private boolean complete,audible;
    private long offsetUs;

    private GameRecordingAudio(Context context,MediaProjection projection,long epoch,int uid){
        this.context=context.getApplicationContext();
        videoEpochNs=epoch;
        worker=new Thread(()->{
            try {
                temporary=File.createTempFile("phi-game-audio-", ".m4a",this.context.getCacheDir());
                Api29.capture(this,projection,uid);
            } catch(Exception|OutOfMemoryError error){
                complete=false;
                log(words("游戏声音采集失败，将保留画面。","Game audio capture failed. Keeping the video.")+" "+error.getMessage());
            } finally {
                if(abandoned || !complete)discard();
            }
        },"phi-game-audio");
    }

    static GameRecordingAudio start(Context context,MediaProjection projection,long videoEpochNs){
        if(!RecordingPreferences.gameAudioEnabled(context)){
            log(words("仅录画面。可在「画质与声音」中开启游戏内录。","Video only. Enable game audio in Video & audio."));
            return null;
        }
        if(Build.VERSION.SDK_INT<29 || projection==null ||
                context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            log(Build.VERSION.SDK_INT<29 ? words("Android 10 以下仅支持录制画面。","Game audio requires Android 10.")
                    : projection==null ? words("本次未收到录屏授权，无法内录。","No active screen projection for game audio.")
                    : words("录音权限未授予。请在「画质与声音」中授权后重试。","Audio permission is missing. Allow it in Video & audio."));
            return null;
        }
        try {
            TouchService touch=TouchService.Companion.getCurrent();
            String target=touch==null?null:touch.getTargetPackage();
            if(target==null||target.isEmpty())throw new IllegalStateException("No active game");
            int uid=context.getPackageManager().getApplicationInfo(target,0).uid;
            GameRecordingAudio session=new GameRecordingAudio(context,projection,videoEpochNs,uid);
            session.worker.start();
            return session;
        } catch(Exception|OutOfMemoryError error){
            log(words("无法录制当前游戏声音，本次仅保存画面。","Cannot capture this game's audio. Saving video only.")+" "+error.getMessage());
            return null;
        }
    }

    void stopCapture(){stopping=true;}

    /** Keep the completed video until its replacement, including the audio track, has finalized. */
    void finish(RecordingFiles video,boolean valid){
        stopCapture();
        RecordingFiles merged=null;
        try {
            worker.join(4500);
            if(worker.isAlive()){
                log(words("音轨结束超时，保留原始画面。","Audio finalization timed out. Keeping the original video."));
                return;
            }
            if(!valid)return;
            if(!complete){
                log(words("未取得完整 AAC 音轨，已保留原视频。","No complete AAC track. The original video was kept."));
                return;
            }
            if(!audible){
                log(words("本次游戏音轨一直静音，已保留画面。请检查媒体音量以及游戏和系统的内录限制。","The game audio was silent. Check media volume and playback capture restrictions. Video saved."));
                return;
            }
            merged=new RecordingFiles(context);
            GameAudioMuxer.merge(video.descriptor.getFileDescriptor(),temporary.getPath(),
                    merged.descriptor.getFileDescriptor(),offsetUs);
            // R15 finish(true) treats a failed MediaStore update as a logging issue.
            // Confirm the new item is public before permitting removal of the source.
            merged.descriptor.getFileDescriptor().sync();
            ContentValues ready=new ContentValues();
            ready.put(MediaStore.Video.Media.IS_PENDING,0);
            if(context.getContentResolver().update(merged.uri,ready,null,null)!=1)
                throw new IOException("MediaStore did not publish the combined video");
            merged.finish(true);
            merged=null;
            valid=false;
            log(words("游戏音轨已写入视频。","Game audio was added to the video."));
        } catch(InterruptedException interrupted){
            Thread.currentThread().interrupt();
        } catch(Exception|OutOfMemoryError error){
            log(words("音轨合并失败，保留原始画面。","Could not combine the audio track. Keeping the original video.")+" "+error.getMessage());
        } finally {
            abandoned=true;
            try { if(merged!=null)merged.finish(false); }
            finally { try { if(video!=null)video.finish(valid); } finally { discard(); } }
        }
    }

    /** A number of audio HALs report boot-time timestamps or a stale
     * position before the first read. Keep the measured start in that case. */
    static long audioOffset(long timestamp,long position,int rate,long epoch,long fallbackUs){
        if(timestamp<=0||rate<=0||position<0||position>rate*3L)return -1;
        long delta=(timestamp-epoch-position*1000000000L/rate)/1000;
        return delta< -250000 || delta>fallbackUs+500000 || delta<fallbackUs-500000
                ?-1:Math.max(0,delta);
    }

    private void discard(){File file=temporary;if(file!=null)file.delete();}
    private static void log(String text){RuntimeState.INSTANCE.log(text);}

    /** Isolate playback-capture classes from Android 8 and 9's verifier. */
    private static final class Api29 {
        static void capture(GameRecordingAudio session,MediaProjection projection,int uid) throws Exception {
            // Keep this game's UID on every attempt. Some devices only open a
            // 44.1 kHz input or cannot combine playback usage rules with UID filtering.
            Exception failure=null;
            for(int attempt=0;attempt<4 && !session.stopping;attempt++){
                session.sampleRate=(attempt%2==0)?48000:44100;
                int channels=attempt<2?2:1;
                session.tryAlternate=attempt==0;
                try {
                    AudioPlaybackCaptureConfiguration.Builder builder=
                            new AudioPlaybackCaptureConfiguration.Builder(projection).addMatchingUid(uid);
                    if(attempt==0)builder.addMatchingUsage(AudioAttributes.USAGE_GAME)
                            .addMatchingUsage(AudioAttributes.USAGE_MEDIA).addMatchingUsage(AudioAttributes.USAGE_UNKNOWN);
                    captureOnce(session,builder.build(),channels);
                    return;
                } catch(SecurityException denied){throw denied;}
                catch(Exception error){
                    if(session.stopping || session.audible || session.complete)throw error;
                    failure=error;
                    if(attempt<3)log(words("游戏内录无数据或格式不可用，切换采样格式。","No game sound or unsupported input. Trying another format."));
                }
            }
            if(failure!=null && !session.stopping)throw failure;
        }

        static void captureOnce(GameRecordingAudio session,AudioPlaybackCaptureConfiguration capture,int channels)throws Exception {
            int rate=session.sampleRate;
            AudioRecord record=null;
            MediaCodec codec=null;
            MediaMuxer muxer=null;
            try {
                record=open(capture,channels==2?AudioFormat.CHANNEL_IN_STEREO:AudioFormat.CHANNEL_IN_MONO,rate);
                MediaFormat format=MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC,rate,channels);
                format.setInteger(MediaFormat.KEY_AAC_PROFILE,MediaCodecInfo.CodecProfileLevel.AACObjectLC);
                format.setInteger(MediaFormat.KEY_BIT_RATE,channels==2?160000:96000);
                codec=MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
                codec.configure(format,null,null,MediaCodec.CONFIGURE_FLAG_ENCODE);
                codec.start();
                muxer=new MediaMuxer(session.temporary.getPath(),MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
                if(session.stopping)return;
                long origin=System.nanoTime();
                record.startRecording();
                if(record.getRecordingState()!=AudioRecord.RECORDSTATE_RECORDING)throw new IOException("AudioRecord failed to start");
                session.offsetUs=Math.max(0,(origin-session.videoEpochNs)/1000);
                encode(session,record,codec,muxer,channels);
            } finally {
                if(record!=null){
                    try { if(record.getRecordingState()==AudioRecord.RECORDSTATE_RECORDING)record.stop(); }catch(RuntimeException ignored){}
                    try { record.release(); }catch(RuntimeException ignored){}
                }
                if(codec!=null){
                    try { codec.stop(); }catch(RuntimeException ignored){}
                    try { codec.release(); }catch(RuntimeException ignored){}
                }
                if(muxer!=null)muxer.release();
            }
        }

        static AudioRecord open(AudioPlaybackCaptureConfiguration capture,int mask,int rate) throws IOException {
            int min=AudioRecord.getMinBufferSize(rate,mask,AudioFormat.ENCODING_PCM_16BIT);
            if(min<=0)throw new IOException("Unsupported PCM format");
            AudioFormat format=new AudioFormat.Builder().setSampleRate(rate).setChannelMask(mask)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build();
            AudioRecord record=new AudioRecord.Builder().setAudioFormat(format)
                    .setAudioPlaybackCaptureConfig(capture).setBufferSizeInBytes(Math.max(min*2,32768)).build();
            if(record.getState()==AudioRecord.STATE_INITIALIZED)return record;
            record.release();
            throw new IOException("Game audio input unavailable");
        }

        static void encode(GameRecordingAudio session,AudioRecord record,MediaCodec codec,MediaMuxer muxer,int channels) throws IOException {
            int rate=session.sampleRate;
            int frameBytes=channels*2,input=-1,track=-1,samples=0;
            ByteBuffer direct=ByteBuffer.allocateDirect(1024*frameBytes).order(ByteOrder.nativeOrder());
            long started=SystemClock.elapsedRealtime();
            long frames=0,deadline=0,firstPacketUs=0;
            boolean eos=false,calibrated=false;
            AudioTimestamp timestamp=new AudioTimestamp();
            MediaCodec.BufferInfo info=new MediaCodec.BufferInfo();
            for(;;){
                if(!session.stopping && session.tryAlternate && !session.audible
                        && SystemClock.elapsedRealtime()-started>=4500)
                    throw new IOException("Silent or stalled playback input");
                if(session.stopping && deadline==0)deadline=SystemClock.elapsedRealtime()+2500;
                if(deadline!=0 && SystemClock.elapsedRealtime()>deadline)throw new IOException("AAC finalization timed out");
                boolean progressed=false;
                if(!eos){
                    if(input<0)input=codec.dequeueInputBuffer(0);
                    if(input>=0){
                        long pts=frames*1000000L/rate;
                        if(session.stopping){
                            // The encoder never retains an AudioRecord read across shutdown.
                            codec.queueInputBuffer(input,0,0,pts,MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            input=-1;eos=true;progressed=true;
                        } else {
                            ByteBuffer pcm=codec.getInputBuffer(input);
                            pcm.clear();
                            int len=Math.min(1024,pcm.capacity()/frameBytes)*frameBytes;
                            if(len==0)throw new IOException("AAC input buffer is too small");
                            // AudioRecord requires a direct buffer. Vendor AAC
                            // codecs need not expose directly writable memory.
                            direct.clear();
                            int bytes=record.read(direct,len,AudioRecord.READ_NON_BLOCKING);
                            if(bytes<0 && session.stopping)continue;
                            if(bytes<0 && session.audible){
                                session.stopping=true;
                                log(words("内录中断，正在保存已采集的音轨。","Playback capture ended. Saving the audio received so far."));
                                continue;
                            }
                            if(bytes<0 || bytes%frameBytes!=0)throw new IOException("PCM read failed: "+bytes);
                            if(bytes>0){
                                if(!session.audible){
                                    for(int i=0;i<bytes;i+=2)if(Math.abs((int)direct.getShort(i))>1){
                                        session.audible=true;
                                        log(words("已收到游戏声音 · ","Game audio detected · ")+rate+" Hz · "+channels+" ch");
                                        break;
                                    }
                                }
                                direct.position(0);direct.limit(bytes);
                                pcm.put(direct);
                                codec.queueInputBuffer(input,0,bytes,pts,0);
                                frames+=bytes/frameBytes;input=-1;progressed=true;
                                if(!calibrated && frames<rate){
                                    try{
                                        if(record.getTimestamp(timestamp,AudioTimestamp.TIMEBASE_MONOTONIC)==AudioRecord.SUCCESS){
                                            long adjusted=audioOffset(timestamp.nanoTime,timestamp.framePosition,rate,
                                                    session.videoEpochNs,session.offsetUs);
                                            if(adjusted>=0){session.offsetUs=adjusted;calibrated=true;}
                                        }
                                    }catch(RuntimeException unavailable){calibrated=true;}
                                }
                            }
                        }
                    }
                }
                int out=codec.dequeueOutputBuffer(info,0);
                if(out==MediaCodec.INFO_OUTPUT_FORMAT_CHANGED){
                    if(track>=0)throw new IOException("Unexpected AAC format change");
                    track=muxer.addTrack(codec.getOutputFormat());muxer.start();progressed=true;
                } else if(out>=0){
                    boolean done=(info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0;
                    try {
                        // Some AAC encoders return a negative-PTS priming packet. It
                        // precedes the first PCM sample and MediaMuxer requires PTS >= 0.
                        if(info.size>0 && info.presentationTimeUs>=0 && (info.flags&MediaCodec.BUFFER_FLAG_CODEC_CONFIG)==0){
                            if(track<0)throw new IOException("AAC format missing");
                            if(samples==0)firstPacketUs=info.presentationTimeUs;
                            info.presentationTimeUs-=firstPacketUs;
                            muxer.writeSampleData(track,codec.getOutputBuffer(out),info);samples++;
                        }
                    } finally { codec.releaseOutputBuffer(out,false); }
                    if(done){
                        if(track>=0 && samples>0){muxer.stop();session.offsetUs+=firstPacketUs;session.complete=true;}
                        return;
                    }
                    progressed=true;
                }
                if(!progressed)SystemClock.sleep(3);
            }
        }
    }
}

package dev.uminory.orbit;

import android.Manifest;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.media.MediaRecorder;
import android.net.Uri;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.mozilla.geckoview.*;
import org.mozilla.geckoview.GeckoSession.PromptDelegate;

final class Transfers implements PromptDelegate {
    private final MainActivity a;
    private final ExecutorService io=Executors.newFixedThreadPool(2);
    private final File root;
    private FilePrompt prompt;
    private GeckoResult<PromptResponse> pending;
    private InputStream stream;
    private MediaRecorder recorder;
    private AlertDialog recording;
    private File audio;
    private int ticket=100;
    private static final int SAVE=1;
    private static final String MIC=Manifest.permission.RECORD_AUDIO;

    Transfers(MainActivity owner){
        a=owner;
        root=new File(a.getCacheDir(),"attachments");
        io.execute(()->{
            File[] dirs=root.listFiles();
            if(dirs!=null) for(File d:dirs)
                if(d.lastModified()<System.currentTimeMillis()-86400000L){
                    File[] files=d.listFiles();
                    if(files!=null) for(File f:files) f.delete();
                    d.delete();
                }
        });
    }

    @Override public GeckoResult<PromptResponse> onFilePrompt(GeckoSession s,FilePrompt p){
        if(!a.portal || pending!=null || p.type==FilePrompt.Type.FOLDER)
            return GeckoResult.fromValue(p.dismiss());
        prompt=p;
        pending=new GeckoResult<>();
        int id=++ticket;
        new AlertDialog.Builder(a).setTitle("添加附件 · "+MainActivity.SITE)
            .setItems(new String[]{"文件或图片","录制音频 · M4A"},(d,i)->{
                if(id!=ticket || pending==null) return;
                if(i==0) launch(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .putExtra(Intent.EXTRA_ALLOW_MULTIPLE,p.type==FilePrompt.Type.MULTIPLE),id);
                else if(a.checkSelfPermission(MIC)==PackageManager.PERMISSION_GRANTED) permission(id);
                else a.requestPermissions(new String[]{MIC},id);
            }).setOnCancelListener(d->{ if(id==ticket) cancelUpload(); }).show();
        return pending;
    }

    private void launch(Intent intent,int id){
        try { a.startActivityForResult(intent,id); }
        catch(RuntimeException e){ result(id,null); a.note("无法打开系统文件选择器"); }
    }

    void permission(int id){
        if(ticket!=id || pending==null) return;
        if(a.checkSelfPermission(MIC)!=PackageManager.PERMISSION_GRANTED){ cancelUpload(); return; }
        try {
            audio=new File(directory(),"voice-"+System.currentTimeMillis()+".m4a");
            recorder=new MediaRecorder();
            recorder.setAudioSource(MediaRecorder.AudioSource.MIC);
            recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            recorder.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            recorder.setAudioSamplingRate(44100);
            recorder.setAudioEncodingBitRate(128000);
            recorder.setOutputFile(audio);
            recorder.setMaxDuration(300000);
            recorder.setOnInfoListener((r,what,extra)->{
                if(r==recorder && what==MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED){
                    cancelUpload(); a.note("已达五分钟上限，录音已取消");
                }
            });
            recorder.prepare();
            recorder.start();
            recording=new AlertDialog.Builder(a).setTitle("正在录音")
                .setMessage("请在五分钟内完成。切到后台会取消。确认后网站可读取音频。")
                .setPositiveButton("作为附件",(d,i)->{
                    if(recorder==null) return;
                    try { recorder.stop(); }
                    catch(RuntimeException e){ cancelUpload(); a.note("录音过短"); return; }
                    recorder.release(); recorder=null;
                    finish(new Uri[]{Uri.fromFile(audio)});
                }).setNegativeButton("取消",(d,i)->cancelUpload())
                .setOnCancelListener(d->cancelUpload()).show();
        } catch(Exception e){ cancelUpload(); a.note("无法启动录音"); }
    }

    void stopRecording(){
        if(recorder!=null) cancelUpload();
    }
    void cancelUpload(){
        if(recorder!=null){
            recorder.release(); recorder=null;
            if(recording!=null) recording.dismiss();
            if(audio!=null) audio.delete();
        }
        finish(null);
    }
    private void finish(Uri[] uris){
        if(pending==null) return;
        var result=pending;
        var p=prompt;
        pending=null; prompt=null;
        if(!p.isComplete()) result.complete(uris==null?p.dismiss():p.confirm(a,uris));
    }
    private File directory() throws IOException {
        File dir=new File(root,UUID.randomUUID().toString());
        if(!dir.mkdirs()) throw new IOException();
        return dir;
    }
    private String name(Uri uri){
        try(var c=a.getContentResolver().query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c!=null && c.moveToFirst()){
                String n=c.getString(0);
                if(n!=null && !n.startsWith(".") && n.length()>0 && n.length()<160)
                    return n.replaceAll("[^\\p{L}\\p{N}._ -]","_");
            }
        }
        return "attachment";
    }

    void result(int id,Intent data){
        if(id==SAVE){ save(data==null?null:data.getData()); return; }
        if(id!=ticket || pending==null) return;
        if(data==null){ cancelUpload(); return; }
        List<Uri> list=new ArrayList<>();
        ClipData clip=data.getClipData();
        if(clip==null) list.add(data.getData());
        else for(int i=0;i<clip.getItemCount();i++) list.add(clip.getItemAt(i).getUri());
        if(list.isEmpty() || list.size()>16 || (list.size()>1 && prompt.type!=FilePrompt.Type.MULTIPLE)){
            cancelUpload(); a.note("请检查文件数量，最多 16 项"); return;
        }
        a.note("正在准备附件");
        io.execute(()->{
            List<File> copies=new ArrayList<>();
            try {
                long remaining=256L<<20;
                for(Uri u:list){
                    if(u==null || !"content".equals(u.getScheme())) throw new IOException();
                    File f=new File(directory(),name(u));
                    copies.add(f);
                    try(InputStream in=a.getContentResolver().openInputStream(u);
                        OutputStream out=new FileOutputStream(f)){
                        byte[] buf=new byte[65536];
                        int n;
                        while((n=in.read(buf))!=-1){
                            if((remaining-=n)<0 || Thread.interrupted()) throw new IOException();
                            out.write(buf,0,n);
                        }
                    }
                }
                a.runOnUiThread(()->{
                    if(ticket==id && pending!=null && a.portal)
                        finish(copies.stream().map(Uri::fromFile).toArray(Uri[]::new));
                    else copies.forEach(File::delete);
                });
            } catch(Exception e){
                copies.forEach(File::delete);
                a.runOnUiThread(()->{ if(ticket==id){cancelUpload(); a.note("无法读取附件或合计超过 256 MiB");} });
            }
        });
    }

    void download(WebResponse response){
        if(response.body==null) return;
        if(stream!=null || !a.portal || !response.isSecure || response.statusCode/100!=2){
            closeStream(response.body); a.note("下载不可用或已有待保存文件"); return;
        }
        stream=response.body;
        String type=response.headers.get("Content-Type");
        if(type==null) type="application/octet-stream";
        String title=android.webkit.URLUtil.guessFileName(response.uri,
                response.headers.get("Content-Disposition"),type);
        launch(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
            .setType(type.split(";")[0]).putExtra(Intent.EXTRA_TITLE,title),SAVE);
    }

    private void save(Uri uri){
        InputStream body=stream; stream=null;
        if(body==null) return;
        if(uri==null || !"content".equals(uri.getScheme())){ closeStream(body); return; }
        io.execute(()->{
            try(InputStream in=body; OutputStream out=a.getContentResolver().openOutputStream(uri,"w")){
                byte[] buf=new byte[65536];
                int n;
                while((n=in.read(buf))!=-1) out.write(buf,0,n);
            }catch(Exception e){ a.runOnUiThread(()->a.note("下载中断，请删除不完整文件")); return; }
            a.runOnUiThread(()->a.note("文件已保存"));
        });
    }
    private void closeStream(InputStream in){
        io.execute(()->{try{in.close();}catch(IOException ignored){}});
    }
    void close(){
        cancelUpload();
        save(null);
        io.shutdown();
    }
}

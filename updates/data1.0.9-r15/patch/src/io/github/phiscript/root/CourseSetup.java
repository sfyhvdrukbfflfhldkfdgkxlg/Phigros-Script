package io.github.phiscript.root;

import android.app.Activity;
import android.app.AlertDialog;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import io.github.phiscript.AppSettings;
import io.github.phiscript.RuntimeState;
import io.github.phiscript.assets.ChartLibrary;
import io.github.phiscript.assets.ChartLocation;
import io.github.phiscript.assets.ExternalCharts;
import io.github.phiscript.vision.SongCandidate;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import static io.github.phiscript.root.UiDesign.words;

/** Preparation only. A previous choice must never bypass actual game
 * identification, chart preflight or the clock for any song in the course. */
final class CourseSetup {
    private CourseSetup(){}
    static final String PREF="course_preparation_";
    static String key(ChartLocation c){return c.getSongId()+"\n"+c.getDifficulty();}
    static Map<String,ChartLocation> unique(ChartLocation[] picks){
        Map<String,ChartLocation> result=new LinkedHashMap<>();
        if(picks.length!=3)throw new IllegalArgumentException("Expected three charts");
        for(ChartLocation c:picks){
            if(c==null)throw new IllegalArgumentException("Incomplete course");
            result.put(key(c),c);
        }
        return result;
    }

    static void open(Activity a){
        if(RootPanel.blocked(a) || !ExternalCharts.ensurePhigrosSelected(a))return;
        ChartLibrary library=RuntimeState.INSTANCE.getLibrary();
        if(library==null || library.getLocations().isEmpty()){
            RootPanel.message(a,words("准备课题","Prepare course"),words("请先选择 Phigros 谱库。","Select a Phigros library first."));
            return;
        }
        AppSettings prefs=new AppSettings(a);
        Map<String,String> titles=new HashMap<>();
        Map<String,ChartLocation> entries=new HashMap<>();
        for(SongCandidate song:library.songs())titles.put(song.getId(),song.getTitle());
        for(ChartLocation c:library.getLocations())entries.put(key(c),c);
        ChartLocation[] choices=new ChartLocation[3];
        TextView[] detail=new TextView[3];
        LinearLayout form=new LinearLayout(a);form.setOrientation(LinearLayout.VERTICAL);
        int pad=UiDesign.dp(a,18);form.setPadding(pad,UiDesign.dp(a,8),pad,UiDesign.dp(a,8));
        form.addView(UiDesign.stateBanner(a,UiDesign.TONE_NEUTRAL,words("先准备，再进课题","Before starting a course"),
                words("建议先备齐触点，避免切歌时等待下载。选曲只用于准备，演奏仍按画面识别。已有触点可直接关闭，在游戏课题选曲页启动打谱，等通道就绪再开始。",
                        "Prepare touches now to avoid downloads between songs. Playback still verifies each song on screen. If ready, close this panel and start detection at course selection. Wait for readiness before playing.")));
        LinearLayout list=UiDesign.sectionCard(a,words("曲目和难度","SONGS AND DIFFICULTIES"));
        form.addView(list,UiDesign.space(a,-1,-2,10));
        ScrollView scroll=new ScrollView(a);scroll.addView(form);
        AlertDialog dialog=UiDesign.dialog(a,words("课题连续校准","Course alignment"))
                .setView(scroll).setNegativeButton(words("关闭","Close"),null)
                .setPositiveButton(words("准备三首","Prepare all"),null).create();
        Runnable refresh=()->{
            int count=0;
            for(int i=0;i<3;i++){
                ChartLocation c=choices[i];
                if(c!=null)count++;
                UiMotion.state(detail[i],c==null?words("按曲名、编号或难度搜索","Search by title, ID or difficulty"):
                        titles.getOrDefault(c.getSongId(),c.getAssetKey())+" / "+c.getDifficulty());
            }
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(count==3);
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setText(words("准备","Prepare")+" "+count+"/3");
        };
        for(int i=0;i<3;i++){
            final int slot=i;
            choices[i]=entries.get(prefs.text(PREF+i,""));
            if(i>0)list.addView(UiDesign.divider(a));
            detail[i]=UiDesign.text(a,"",13,UiDesign.palette(a).inkSecondary,false);
            String title=words("第 "+(i+1)+" 首","Song "+(i+1));
            list.addView(UiDesign.rowWithDetail(a,UiDesign.LIBRARY,title,detail[i],()->
                    RootPanel.pickChart(a,library,title,words("选择曲名和难度，允许重复选曲","Choose a song and difficulty. Repeats are allowed."),
                            (selected,label)->{
                                if(!dialog.isShowing())return;
                                choices[slot]=selected;
                                prefs.save(PREF+slot,key(selected));
                                refresh.run();
                            })));
        }
        UiDesign.show(dialog);
        refresh.run();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{
            dialog.dismiss();
            if(RuntimeState.INSTANCE.getLibrary()!=library){
                RootPanel.message(a,words("谱库已切换","Library changed"),ExternalCharts.selectionChanged().getMessage());
                return;
            }
            PreparedChartsUi.course(a,library,choices.clone());
        });
    }
}

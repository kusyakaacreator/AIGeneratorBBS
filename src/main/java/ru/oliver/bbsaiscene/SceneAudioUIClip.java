package ru.oliver.bbsaiscene;
import mchorse.bbs_mod.film.replays.Replay;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.film.IUIClipsDelegate;
import mchorse.bbs_mod.ui.film.clips.UIAudioClip;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIOverlay;
import mchorse.bbs_mod.ui.framework.elements.overlay.UIStringOverlayPanel;
import mchorse.bbs_mod.ui.utils.UI;
import java.util.*;
final class SceneAudioUIClip extends UIAudioClip<SceneAudioClip>{
    SceneAudioUIClip(SceneAudioClip clip,IUIClipsDelegate editor){super(clip,editor);}
    @Override protected void registerPanels(){
        super.registerPanels();
        UIButton choose=new UIButton(IKey.raw("Выбрать персонажа Replay"),b->openActorPicker());choose.w(230).h(26);
        this.panels.add(section(IKey.raw("Звук персонажа / пространственный звук"),UI.row(6,choose),
            UI.labelRow(IKey.raw("ID персонажа Replay"),150,textbox(500,this.clip.actorId)),
            UI.labelRow(IKey.raw("Повторять до конца клипа"),toggle(IKey.raw("Зациклить звук"),this.clip.looping)),
            UI.labelRow(IKey.raw("Дальность слышимости, блоки"),150,trackpad(this.clip.maxDistance).limit(1.0D,256.0D))));
    }
    private void openActorPicker(){
        List<String> labels=new ArrayList<>();Map<String,String> ids=new LinkedHashMap<>();
        String global="Без привязки — фоновый звук";labels.add(global);ids.put(global,"");
        if(this.editor.getFilm()!=null)for(Replay r:this.editor.getFilm().replays.getList()){
            String label=r.label.get()+" ["+r.getId()+"]";labels.add(label);ids.put(label,r.getId());
        }
        String current=ids.entrySet().stream().filter(e->e.getValue().equals(this.clip.actorId.get())).map(Map.Entry::getKey).findFirst().orElse(global);
        UIStringOverlayPanel picker=new UIStringOverlayPanel(IKey.raw("Источник звука — выбери персонажа"),true,labels,s->{this.clip.actorId.set(ids.getOrDefault(s,""));this.fillData();});
        picker.set(current);UIOverlay.addOverlay(getContext(),picker);
    }
}

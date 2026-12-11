package ru.oliver.bbsaiscene;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.ui.framework.UIContext;
import mchorse.bbs_mod.ui.framework.elements.UIElement;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIButton;
import mchorse.bbs_mod.ui.framework.elements.buttons.UIToggle;
import mchorse.bbs_mod.ui.framework.elements.input.UITrackpad;
import mchorse.bbs_mod.ui.framework.elements.overlay.*;
import mchorse.bbs_mod.ui.framework.elements.utils.UIText;
import mchorse.bbs_mod.ui.utils.UI;
import java.util.*;
import java.util.function.Consumer;
final class AiSceneAudioOverlay extends UIOverlayPanel{
    record ActorChoice(String id,String label){}
    record Settings(String soundLink,boolean looping,double startSeconds,String actorId,double maxDistance,double volume){}
    private static final String GLOBAL="Без привязки — фоновый звук";
    private final UIContext context;private final Consumer<Settings> onSave;private final Map<String,String> actorIds=new LinkedHashMap<>();
    private final UITrackpad start,volume,distance;private final UIToggle loop;private final UIButton soundButton,actorButton;
    private String sound,actor,actorLabel;
    AiSceneAudioOverlay(UIContext context,Settings settings,List<ActorChoice> choices,Consumer<Settings> onSave){
        super(IKey.raw("Настройка звука сцены"));this.context=context;this.onSave=onSave;
        sound=settings.soundLink()==null?"":settings.soundLink();actor=settings.actorId()==null?"":settings.actorId();
        actorIds.put(GLOBAL,"");if(choices!=null)for(ActorChoice c:choices){if(c.id()==null||c.id().isBlank())continue;String label=c.label()+" ["+c.id()+"]";actorIds.put(label,c.id());}
        actorLabel=actorIds.entrySet().stream().filter(e->e.getValue().equals(actor)).map(Map.Entry::getKey).findFirst().orElse(GLOBAL);
        soundButton=new UIButton(IKey.raw(soundLabel()),b->chooseSound());soundButton.w(230).h(28);
        actorButton=new UIButton(IKey.raw(actorLabel()),b->chooseActor());actorButton.w(230).h(28);
        start=new UITrackpad(v->{}).limit(0,500).increment(.1);start.setValue(settings.startSeconds());start.w(220).h(26);
        volume=new UITrackpad(v->{}).limit(0,1).increment(.05);volume.setValue(settings.volume());volume.w(220).h(26);
        distance=new UITrackpad(v->{}).limit(1,256).increment(1);distance.setValue(settings.maxDistance());distance.w(220).h(26);
        loop=new UIToggle(IKey.raw("Повторять звук до конца сцены"),settings.looping(),t->{});loop.w(300).h(24);
        UIButton save=new UIButton(IKey.raw("Сохранить настройки звука"),b->save());save.w(230).h(28);
        UIButton cancel=new UIButton(IKey.raw("Отмена"),b->close());cancel.w(110).h(28);
        UIText note=new UIText("Привязанный звук исходит из позиции персонажа и затихает до нуля за пределами заданной дальности. Без привязки он остаётся фоновым.");note.w(455).h(38);
        UIElement body=UI.column(8,UI.row(8,soundButton,actorButton),UI.labelRow(IKey.raw("Начать воспроизведение, сек."),185,start),loop,
            UI.labelRow(IKey.raw("Громкость"),185,volume),UI.labelRow(IKey.raw("Дальность, блоки"),185,distance),note,UI.row(8,save,cancel));
        body.relative(this.content).x(12).y(12).w(1.0F,-24);this.content.add(body);
    }
    private void chooseSound(){
        UISoundOverlayPanel picker=new UISoundOverlayPanel(s->{if(s==null)return;sound=s.toString();soundButton.label=IKey.raw(soundLabel());},context);
        if(!sound.isBlank())picker.set(Link.create(sound));UIOverlay.addOverlay(context,picker);
    }
    private void chooseActor(){
        UIStringOverlayPanel picker=new UIStringOverlayPanel(IKey.raw("Источник звука — выбери персонажа"),true,List.copyOf(actorIds.keySet()),s->{actorLabel=s==null?GLOBAL:s;actor=actorIds.getOrDefault(actorLabel,"");actorButton.label=IKey.raw(actorLabel);});
        picker.set(actorLabel);UIOverlay.addOverlay(context,picker);
    }
    private void save(){
        if(sound==null||sound.isBlank()){onSave.accept(new Settings("",false,0,"",32,1));close();return;}
        onSave.accept(new Settings(sound,loop.getValue(),clamp(start.getValue(),0,500),actor,clamp(distance.getValue(),1,256),clamp(volume.getValue(),0,1)));close();
    }
    private String soundLabel(){if(sound==null||sound.isBlank())return"Выбрать аудиофайл";String p=sound;int x=Math.max(p.lastIndexOf('/'),p.lastIndexOf('\\'));return"Звук: "+(x>=0?p.substring(x+1):p);}
    private static double clamp(double v,double a,double b){return Double.isFinite(v)?Math.max(a,Math.min(b,v)):a;}
    @Override public int getPreferredWidth(){return 510;}
    @Override public int getContentHeight(){return 255;}
}

package ru.oliver.bbsaiscene;
import mchorse.bbs_mod.api.BBSAddonMod;
import mchorse.bbs_mod.api.Subscribe;
import mchorse.bbs_mod.api.events.RegisterCameraClipsEvent;
import mchorse.bbs_mod.camera.clips.ClipFactoryData;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.ui.utils.icons.Icons;
public final class BbsCoreAddon implements BBSAddonMod {
    @Subscribe public void registerCameraClips(RegisterCameraClipsEvent event) {
        event.factory.register(Link.bbs("ai_scene_audio"), SceneAudioClip.class,new ClipFactoryData(Icons.SOUND,0xFF5A9BCB));
    }
}

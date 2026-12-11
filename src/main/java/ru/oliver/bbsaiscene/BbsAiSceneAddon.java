package ru.oliver.bbsaiscene;

import mchorse.bbs_mod.api.BBSAddonMod;
import mchorse.bbs_mod.api.Subscribe;
import mchorse.bbs_mod.api.client.events.RegisterDashboardPanelsEvent;
import mchorse.bbs_mod.l10n.keys.IKey;
import mchorse.bbs_mod.ui.utils.icons.Icons;
import mchorse.bbs_mod.ui.film.clips.UIClip;

/** Client-side BBS extension entrypoint. */
public final class BbsAiSceneAddon implements BBSAddonMod {
    @Subscribe
    public void registerDashboardPanel(RegisterDashboardPanelsEvent event) {
        UIClip.setup();
        UIClip.register(SceneAudioClip.class,(clip,editor)->new SceneAudioUIClip(clip,editor));
        event.dashboard.getPanels().registerPanel(
            new AiSceneGeneratorPanel(event.dashboard),
            IKey.raw("AI Generator BBS"),
            Icons.SCENE
        );
    }
}

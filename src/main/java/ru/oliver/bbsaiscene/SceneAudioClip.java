package ru.oliver.bbsaiscene;
import mchorse.bbs_mod.BBSModClient;
import mchorse.bbs_mod.audio.SoundBuffer;
import mchorse.bbs_mod.audio.SoundManager;
import mchorse.bbs_mod.audio.SoundPlayer;
import mchorse.bbs_mod.camera.clips.CameraClipContext;
import mchorse.bbs_mod.camera.clips.misc.AudioClientClip;
import mchorse.bbs_mod.camera.data.Position;
import mchorse.bbs_mod.film.BaseFilmController;
import mchorse.bbs_mod.forms.entities.IEntity;
import mchorse.bbs_mod.resources.Link;
import mchorse.bbs_mod.settings.values.core.ValueString;
import mchorse.bbs_mod.settings.values.numeric.ValueBoolean;
import mchorse.bbs_mod.settings.values.numeric.ValueFloat;
import mchorse.bbs_mod.utils.clips.ClipContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.Vec3d;
import org.lwjgl.openal.AL10;
/** Native editable BBS audio clip with optional Replay emitter and distance falloff. */
public final class SceneAudioClip extends AudioClientClip {
    public final ValueBoolean looping=new ValueBoolean("looping",false);
    public final ValueString actorId=new ValueString("actor_id","");
    public final ValueFloat maxDistance=new ValueFloat("max_distance",32.0F,1.0F,256.0F);
    public SceneAudioClip(){this.add(looping);this.add(actorId);this.add(maxDistance);}
    @Override public boolean isGlobal(){return true;}
    @Override protected void applyClip(ClipContext context,Position position){
        Link link=this.audio.get(); SoundManager sounds=BBSModClient.getSounds();
        if(link==null||sounds==null)return;
        SoundBuffer buffer=sounds.get(link,true);
        if(buffer==null||!Float.isFinite(buffer.getDuration())||buffer.getDuration()<=0.0F)return;
        String id=this.actorId.get(); boolean attached=id!=null&&!id.isBlank();
        IEntity emitter=attached?findEmitter(context,id):null;
        float gain=clamp(this.volume.get(),0.0F,SoundPlayer.getGainLimit());
        if(attached)gain=emitter==null?0.0F:gain*distanceGain(emitter);
        AudioClientClip.scheduleAudio(context,this,gain,this.looping.get()?buffer.getDuration():0.0F);
        updateEmitter(sounds,emitter,attached);
    }
    private IEntity findEmitter(ClipContext context,String id){
        if(context instanceof CameraClipContext cc){IEntity e=cc.entities.get(id);if(e!=null)return e;}
        if(BBSModClient.getFilms()!=null)for(BaseFilmController c:BBSModClient.getFilms().getControllers()){
            IEntity e=c.getEntities().get(id);if(e!=null)return e;
        }
        return null;
    }
    private float distanceGain(IEntity e){
        MinecraftClient client=MinecraftClient.getInstance();if(client==null||client.gameRenderer==null)return 0.0F;
        Vec3d listener=client.gameRenderer.getCamera().getPos();
        double dx=listener.x-e.getX(),dy=listener.y-(e.getY()+e.getEyeHeight()),dz=listener.z-e.getZ();
        double distance=Math.sqrt(dx*dx+dy*dy+dz*dz);
        double radius=Math.max(1.0D,Math.min(256.0D,this.maxDistance.get()));
        double n=distance/radius;if(!Double.isFinite(n)||n>=1.0D)return 0.0F;
        double left=1.0D-n;return(float)(left*left);
    }
    private void updateEmitter(SoundManager sounds,IEntity emitter,boolean attached){
        for(SoundPlayer p:sounds.getPlayers()){
            if(p.getOwner()!=this)continue;
            /* Keep 3D panning, while this clip controls its own distance volume curve. */
            AL10.alSourcef(p.getSource(),AL10.AL_ROLLOFF_FACTOR,0.0F);
            if(!attached){p.setRelative(true);p.setPosition(0,0,0);p.setVelocity(0,0,0);}
            else if(emitter!=null){
                p.setRelative(false);p.setPosition((float)emitter.getX(),(float)(emitter.getY()+emitter.getEyeHeight()),(float)emitter.getZ());
                Vec3d v=emitter.getVelocity();p.setVelocity((float)v.x,(float)v.y,(float)v.z);
            }else p.setRelative(false);
        }
    }
    private static float clamp(float v,float min,float max){return !Float.isFinite(v)?min:Math.max(min,Math.min(max,v));}
    @Override protected SceneAudioClip create(){return new SceneAudioClip();}
}

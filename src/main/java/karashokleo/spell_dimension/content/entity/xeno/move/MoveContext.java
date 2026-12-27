package karashokleo.spell_dimension.content.entity.xeno.move;

import karashokleo.spell_dimension.content.entity.xeno.XenoEyeGeometry;
import karashokleo.spell_dimension.content.entity.xeno.XenoMotion;
import karashokleo.spell_dimension.content.entity.xeno.XenoSnapshot;
import karashokleo.spell_dimension.content.entity.xeno.XenoTimeline;
import net.minecraft.entity.LivingEntity;
import net.minecraft.particle.ParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public interface MoveContext
{
    XenoMove move();

    XenoSnapshot snapshot();

    Vec3d aim(double age);

    XenoMotion.Pose pose(double age);

    XenoEyeGeometry eye(double age);

    Vec3d impact(Vec3d from, Vec3d to);

    boolean visible(Vec3d from, LivingEntity target);

    Vec3d pad(XenoMotion.Pose hand, double age, int digit);

    void resetHits();

    void markConnected(LivingEntity target);

    @Nullable
    LivingEntity held(int id);

    void setHolding(boolean holding);

    void moveHeld(LivingEntity target, Vec3d point, Vec3d velocity);

    void sound(SoundEvent sound, float volume, float pitch);

    void particles(ParticleEffect effect, Vec3d p, int count, double x, double y, double z, double speed);

    double random();

    void dislodge(Vec3d point, @Nullable Vec3d velocity);

    void clearColumn(Vec3d point, int height);

    boolean strike(LivingEntity target, float base);

    List<LivingEntity> nearby(Vec3d p, double radius, double height);

    void pulse(Vec3d p, double radius, float damage, double force, double up, @Nullable Vec3d pupil);

    void contact(Vec3d from, Vec3d to, double radius, float damage, Vec3d impulse, @Nullable Vec3d source);

    void burst(Vec3d p, float power);

    default void wave(int age, Vec3d landing, double radius, float damage, double force, double up, @Nullable Vec3d pupil)
    {
        XenoTimeline timeline = snapshot().motion().timeline();
        int dt = age - timeline.impact();
        if (dt == 0)
        {
            sound(SoundEvents.ENTITY_GENERIC_EXPLODE, 7, .5f);
        }
        double reach = radius * timeline.waveFront(age);
        pulse(landing, reach, damage, force, up, pupil);
        for (int i = 0; i < 12; i++)
        {
            double angle = i * Math.PI / 6 + dt * .13;
            particles(ParticleTypes.SQUID_INK, landing.add(reach * Math.cos(angle), .65, reach * Math.sin(angle)), 1, .34, .16, .34, .035);
        }
    }
}

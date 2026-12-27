package karashokleo.spell_dimension.content.entity.xeno.move;

import karashokleo.spell_dimension.content.entity.xeno.XenoMotion;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import java.util.function.DoubleFunction;

public final class XenoTrace
{
    protected static final double STEP = 1.35;
    protected static final int INTERVAL = 7;
    private Vec3d lastAim;
    private Vec3d lastBlast;
    private int lastBlastAge;

    protected interface Sample
    {
        Vec3d apply(double age, Vec3d point);
    }

    protected static float power(float radius)
    {
        return MathHelper.clamp(radius * .85f, 1.7f, 4);
    }

    protected void beam(MoveContext context, int time, int interval, float power, DoubleFunction<Vec3d> emitter, float damage, double up)
    {
        trace(
            context,
            time,
            STEP,
            interval,
            power,
            (age, point) ->
            {
                Vec3d source = emitter.apply(age);
                Vec3d hit = context.impact(source, point);
                context.contact(source, hit, context.snapshot().motion().radius(), damage, new Vec3d(0, up, 0), source);
                return hit;
            }
        );
    }

    protected void trace(MoveContext context, int time, double step, int interval, float power, Sample sample)
    {
        XenoMotion m = context.snapshot().motion();
        Vec3d destination = context.aim(time);
        if (lastAim == null || m.tracksFocus() && lastAim.squaredDistanceTo(destination) > 16 * 16)
        {
            lastAim = destination;
        }
        int steps = MathHelper.clamp((int) Math.ceil(lastAim.distanceTo(destination) / step), 1, 64);
        for (int i = 1; i <= steps; i++)
        {
            double fraction = i / (double) steps;
            double age = Math.max(m.timeline().begin(), time - 1 + fraction);
            Vec3d point = m.tracksFocus() ? lastAim.lerp(destination, fraction) : m.path(context.move().progress(m, age));
            Vec3d p = sample.apply(age, point);
            if (p != null && (lastBlast == null || lastBlast.squaredDistanceTo(p) > 10 || time - lastBlastAge >= interval))
            {
                context.burst(p, power);
                lastBlast = p;
                lastBlastAge = time;
            }
        }
        lastAim = destination;
    }
}

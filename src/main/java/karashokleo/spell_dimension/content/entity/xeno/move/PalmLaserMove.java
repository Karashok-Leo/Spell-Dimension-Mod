package karashokleo.spell_dimension.content.entity.xeno.move;

import karashokleo.spell_dimension.content.entity.xeno.*;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

import static karashokleo.spell_dimension.content.entity.xeno.XenoMotion.EMITTER_HEIGHT;
import static karashokleo.spell_dimension.content.entity.xeno.XenoMotion.ease;

public final class PalmLaserMove implements XenoMove.Hand
{
    private static final Rules RULES = new Rules(3.5f, XenoMoves.HAND_TICKS, XenoMoves.HAND_WEIGHT, true, true, 10, null, 0);

    @Override
    public Rules rules()
    {
        return RULES;
    }

    @Override
    public XenoTimeline timeline(int ticks)
    {
        return XenoTimeline.standard(ticks).trace();
    }

    @Override
    public XenoOrder.Path path(Input input)
    {
        if (input.kind() != Kind.LOCKED)
        {
            return Hand.super.path(input);
        }
        Vec3d p = input.point();
        return XenoOrder.Path.line(p, new Vec3d(0, 0, 12));
    }

    @Override
    public boolean tracksFocus(XenoOrder order)
    {
        return order.target() >= 0;
    }

    @Override
    public Vec3d aim(XenoMotion m, Vec3d focus, double age)
    {
        return m.tracksFocus() ? focus : m.path(progress(m, age));
    }

    @Override
    public void gesture(XenoHandRig.Frame frame, XenoHandRig.Gesture g)
    {
        XenoMotion m = frame.motion();
        double age = frame.age();
        int ticks = m.ticks();
        double t = frame.progress();
        double active = frame.active();
        Vec3d opening = frame.opening();
        Vec3d rest = frame.rest();
        double drain = ease((age - m.timeline().end()) / ((ticks - m.timeline().end()) * .46));
        double droop = ease(((age - m.timeline().end()) / (ticks - m.timeline().end()) - .24) / .76);
        g.flat = active * (1 - drain);
        g.fist = active * (.35 * drain - .12 * droop);
        // Limit the palm beam to a downward cone at altitude.
        Vec3d mark = m.path(t);
        Vec3d offset = mark.subtract(opening.add(1, 0, -8)).multiply(1, 0, 1);
        double height = Math.max(26, opening.y - 23 - mark.y);
        Vec3d center = mark.add(0, height, 0).subtract(offset.multiply(.52 * height / Math.hypot(.52 * height, offset.length())));
        Vec3d direction = mark.subtract(center).normalize();
        double recoil = ease((age - m.timeline().begin()) / 2.) * ease((m.timeline().begin() + 8 - age) / 6.);
        double kick = ease((age - m.timeline().begin() - 1) / 3.) * ease((m.timeline().begin() + 12 - age) / 8.);
        g.drive = new Vec3d(.57, -.49 - .29 * kick, .76).normalize();
        g.lead = .86 * active;
        Vec3d suspended = center.subtract(direction.multiply(1.15 * recoil)).add(0, -2.3 * drain, 0);
        g.weight = active * (1 - droop);
        g.anchor = rest.lerp(suspended, g.weight);
        g.local = new Vec3d(0, EMITTER_HEIGHT, 0).multiply(g.weight);
        g.wrist = arm -> arm.face(direction, 0).lerp(new XenoArm.Angles(.38, .29, -.08), droop);
    }

    @Override
    public XenoDigits.Contact contact(XenoMotion m, double age, int i)
    {
        int index = i - 1;
        double t = age - m.timeline().begin() - .42 * index;
        double bend = .31 * ease((t + 9) / 6) * (1 - ease((t + 1) / 2.8)) + .15 * ease((t - 1) / 2) * (1 - ease((t - 3) / 6)) + .045 * (1 + Math.sin(.53 * t + index));
        return new XenoDigits.Contact(0, 0, 0, 0, pose -> 0, bend);
    }

    @Override
    public void sampleVisual(XenoVisual.Frame frame, XenoVisual output)
    {
        output.hand(frame);
        if (frame.casting())
        {
            output.palm = frame.pose().palm();
            output.beam(frame, frame.pose().emitter());
        }
    }

    @Override
    public Execution createExecution()
    {
        return new Cast();
    }

    private static final class Cast implements Execution
    {
        private final XenoTrace trace = new XenoTrace();

        @Override
        public Step tick(MoveContext context, int time)
        {
            XenoMotion m = context.snapshot().motion();
            if (m.timeline().active(time))
            {
                if ((time - m.timeline().begin()) % 10 == 0)
                {
                    context.resetHits();
                    context.sound(SoundEvents.BLOCK_BEACON_AMBIENT, 7, .55f);
                }
                trace.beam(context, time, 5, MathHelper.clamp(m.radius(), 3, 5), age -> context.pose(age).emitter(), 20, .86);
            }
            return Step.CONTINUE;
        }
    }
}

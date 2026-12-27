package karashokleo.spell_dimension.content.entity.xeno.move;

import karashokleo.spell_dimension.content.entity.xeno.*;
import net.minecraft.util.math.Vec3d;

import static karashokleo.spell_dimension.content.entity.xeno.XenoMotion.*;

public final class PalmSlapMove implements XenoMove.Hand
{
    private static final Rules RULES = new Rules(6.5f, XenoMoves.HAND_TICKS, XenoMoves.HAND_WEIGHT, true, true, 7, null, 0);

    @Override
    public Rules rules()
    {
        return RULES;
    }

    @Override
    public XenoPlacement.Profile placement()
    {
        return XenoPlacement.Profile.DROP;
    }

    @Override
    public XenoTimeline timeline(int ticks)
    {
        return XenoTimeline.standard(ticks).wave(ticks);
    }

    @Override
    public int tail(XenoMotion m)
    {
        return Math.min(18, m.ticks() - m.timeline().impact());
    }

    @Override
    public void gesture(XenoHandRig.Frame frame, XenoHandRig.Gesture g)
    {
        XenoMotion m = frame.motion();
        XenoHandRig.Drop drop = frame.drop();
        g.drive = new Vec3d(.64, -.56, .72).normalize();
        g.lead = g.weight = g.flat = drop.wind() * (1 - drop.recover());
        double turn = .23 * (1 - ease(drop.after() / 4.4)) + .13 * drop.recover();
        g.local = new Vec3d(0, 1.68, 2.26 - .09 * drop.press()).multiply(drop.contact());
        g.anchor = drop.anchor();
        g.wrist = arm ->
        {
            XenoArm.Angles slap = arm.face(DOWN, 0);
            return new XenoArm.Angles(slap.roll(), slap.flexion() - turn, slap.deviation());
        };
    }

    @Override
    public XenoDigits.Contact contact(XenoMotion m, double age, int i)
    {
        int impact = m.timeline().impact();
        double beat = Math.min(1, (m.ticks() - impact) / 24.);
        double hook = impact + (4.3 + .73 * i) * beat;
        double peel = impact + (11.5 - .87 * i) * beat;
        double lift = 1 - ease(1 + (age - hook) / (4 * beat)) + ease((age - peel) / (4 * beat));
        return new XenoDigits.Contact(m.a().y, lift * 1.13, 1.16, .071, XenoMotion.Pose::flat, 0);
    }

    private static double radius(XenoMotion m)
    {
        return m.radius() * 1.65 * HAND_SCALE;
    }

    @Override
    public void sampleVisual(XenoVisual.Frame frame, XenoVisual output)
    {
        output.hand(frame);
        XenoMotion m = frame.state().motion();
        output.ground(frame, radius(m));
        output.waveTicks = m.timeline().lastActive() - m.timeline().impact();
    }

    @Override
    public Execution createExecution()
    {
        return new Cast();
    }

    private static final class Cast implements Execution
    {
        @Override
        public Step tick(MoveContext context, int time)
        {
            XenoMotion m = context.snapshot().motion();
            if (m.timeline().active(time))
            {
                if (time == m.timeline().impact())
                {
                    context.burst(m.a(), 2.4f);
                }
                context.wave(time, m.a(), radius(m), 15, 1.7, 1.55, null);
            }
            return Step.CONTINUE;
        }
    }
}

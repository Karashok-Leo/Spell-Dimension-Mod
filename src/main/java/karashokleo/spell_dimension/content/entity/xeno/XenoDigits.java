package karashokleo.spell_dimension.content.entity.xeno;

import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.function.ToDoubleFunction;

import static karashokleo.spell_dimension.content.entity.xeno.XenoMotion.HAND_SCALE;

/**
 * Index zero is the opposing thumb. Model units are scaled once at the wrist.
 */
public record XenoDigits(double x, double base, double length, double radius, double spread)
{
    private static final XenoDigits[] DIGITS = {
        new XenoDigits(-5.55, 4.5, 6.4, 1.6, -.31),
        new XenoDigits(-3.8, 8, 8.8, 1.19, -.25),
        new XenoDigits(-1.21, 8.4, 9.55, 1.24, -.06),
        new XenoDigits(1.4, 8.25, 8.95, 1.15, .135),
        new XenoDigits(3.88, 7.62, 7.05, 1.01, .36)
    };

    public static final int COUNT = DIGITS.length;
    public static final double THUMB_FIRST = 2.65;
    public static final double THUMB_SECOND = 1.55;
    public static final double THUMB_PAD = .94;
    public static final double FIRST_RATIO = .44;
    public static final double SECOND_RATIO = .31;
    public static final double TIP_RATIO = 1 - FIRST_RATIO - SECOND_RATIO;
    public static final double THUMB_TIP = DIGITS[0].length - THUMB_FIRST - THUMB_SECOND;
    public static final double PAD_RATIO = .63;

    public static XenoDigits digit(int i)
    {
        return DIGITS[i];
    }

    public record Chain(Vec3d first, Vec3d second, Vec3d tip, Vec3d pad)
    {
    }

    public record Contact(double level, double lift, double fan, double curl, ToDoubleFunction<XenoMotion.Pose> weight, double bend)
    {
        public static final Contact NONE = new Contact(0, 0, 0, 0, pose -> 0, 0);
    }

    public record ContactData(double level, double lift, double fan, double curl, double weight, double bend)
    {
        public static final ContactData NONE = new ContactData(0, 0, 0, 0, 0, 0);
    }

    public Chain plant(@Nullable World world, Contact contact, XenoMotion.Pose hand, int i)
    {
        return plant(world, contact.level(), contact.lift(), contact.fan(), contact.curl(), hand, i);
    }

    public Chain plant(@Nullable World world, ContactData contact, XenoMotion.Pose hand, int i)
    {
        return plant(world, contact.level(), contact.lift(), contact.fan(), contact.curl(), hand, i);
    }

    // Solve the chain in its flexion plane, then refine against the local floor.
    public Chain plant(@Nullable World world, double level, double lift, double fanScale, double curl, XenoMotion.Pose hand, int i)
    {
        double fan = spread * fanScale;
        Vec3d root = hand.local(x, base, i == 0 ? 1.5 : 0);
        double a = i == 0 ? THUMB_FIRST : length * FIRST_RATIO;
        double b = i == 0 ? THUMB_SECOND : length * SECOND_RATIO;
        double c = i == 0 ? THUMB_TIP : length * TIP_RATIO;
        double pad = i == 0 ? THUMB_PAD : radius * PAD_RATIO;
        double support = level;
        // In the flexion plane the tip traces a circle of fixed radius.
        double f = a + b * Math.cos(curl) + c * Math.cos(2 * curl);
        double h = b * Math.sin(curl) + c * Math.sin(2 * curl);
        double reach = Math.hypot(f, h) * Math.cos(fan);
        double angle = Math.atan2(h, f);
        for (int pass = 0; ; pass++)
        {
            double drop = (root.y - support) / HAND_SCALE - .84 * pad - lift;
            double pitch = Math.asin(MathHelper.clamp(drop / reach, -.45, 1)) - angle;
            Vec3d first = root.add(link(hand, a, fan, pitch));
            Vec3d second = first.add(link(hand, b, fan, pitch + curl));
            Vec3d tip = second.add(link(hand, c, fan, pitch + 2 * curl));
            if (pass == 0 && world != null)
            {
                double floor = XenoMotion.floorHeight(world, MathHelper.floor(tip.x), MathHelper.floor(tip.z), level);
                if (Double.isFinite(floor) && Math.abs(floor - level) > .01)
                {
                    support = MathHelper.clamp(floor, level - 1, level + 2);
                    continue;
                }
            }
            return new Chain(first, second, tip, new Vec3d(tip.x, support, tip.z));
        }
    }

    private static Vec3d link(XenoMotion.Pose hand, double length, double fan, double pitch)
    {
        Vec3d axis = hand.down().multiply(Math.cos(pitch)).add(hand.palm().multiply(Math.sin(pitch)));
        return axis.multiply(Math.cos(fan)).add(hand.across().multiply(Math.sin(fan))).multiply(length * HAND_SCALE);
    }
}

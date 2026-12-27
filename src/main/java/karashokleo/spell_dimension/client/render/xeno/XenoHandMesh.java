package karashokleo.spell_dimension.client.render.xeno;

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import karashokleo.spell_dimension.content.entity.xeno.XenoArm;
import karashokleo.spell_dimension.content.entity.xeno.XenoDigits;
import karashokleo.spell_dimension.content.entity.xeno.XenoMotion;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.VertexFormat;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.List;

import static karashokleo.spell_dimension.content.entity.xeno.XenoMotion.HAND_SCALE;
import static karashokleo.spell_dimension.content.entity.xeno.XenoMotion.ease;

/**
 * One branched control cage driven by the replicated wrist and finger poses.
 */
public final class XenoHandMesh
{
    private final Vec3d origin;
    private final XenoMotion.Pose hand;
    private final double time;
    private final XenoDigits.ContactData[] contacts;
    private final boolean wrappingOut;
    private final Floor floor;

    // One cache per draw, shared by the live hand and all its ghost poses.
    // The sloped apron around an elevated column lifts the skin before it
    // reaches a step. Fit before rebuilding normals, including the fingertip caps.
    protected static final class Floor
    {
        private final Long2DoubleOpenHashMap heights = new Long2DoubleOpenHashMap();
        private final World world;
        private final double level;

        protected Floor(World world, double level)
        {
            this.world = world;
            this.level = level;
        }

        private double height(int x, int z)
        {
            long key = ((long) x << 32) | (z & 0xffffffffL);
            double h = heights.getOrDefault(key, Double.NaN);
            if (Double.isNaN(h))
            {
                h = XenoMotion.floorHeight(world, x, z, level);
                heights.put(key, h);
            }
            return h;
        }

        protected void fit(Vector3d p)
        {
            if (p.y > level + 12)
            {
                return;
            }
            int x = MathHelper.floor(p.x), z = MathHelper.floor(p.z);
            double cap = height(x, z);
            for (int i = x - 1; i <= x + 1; i++)
            {
                for (int k = z - 1; k <= z + 1; k++)
                {
                    double h = height(i, k);
                    if (h <= cap)
                    {
                        continue;
                    }
                    double dx = Math.max(0, Math.abs(p.x - i - .5) - .5);
                    double dz = Math.max(0, Math.abs(p.z - k - .5) - .5);
                    cap = Math.max(cap, h - 2.5 * Math.max(0, Math.sqrt(dx * dx + dz * dz) - .32));
                }
            }
            // Reserve space for the skin shader's displacement.
            double gap = p.y - cap;
            if (gap < .21)
            {
                p.y = cap + .058 + .152 * Math.exp((gap - .21) / .152);
            }
        }
    }

    protected XenoHandMesh(Vec3d origin, XenoMotion.Pose hand, double time, Floor floor, XenoDigits.ContactData[] contacts, boolean wrappingOut)
    {
        this.origin = origin;
        this.hand = hand;
        this.time = time;
        this.contacts = contacts;
        this.wrappingOut = wrappingOut;
        this.floor = floor;
        this.faces = contacts == null ? new ArrayList<>() : null;
    }

    // 8 columns across the hand and 2 through its thickness. Each finger
    // inherits a 2 x 2 patch. The thumb uses a 2 x 2 patch on the radial side.
    private static final int SIDES = 20;
    private static final double[] FLEXION = {Math.toRadians(90), Math.toRadians(105), Math.toRadians(80)};
    private static final XenoSkin SKIN = bindPose();
    private final List<Vec3d> points = new ArrayList<>();
    private final List<int[]> faces;

    private record Ring(Vec3d center, double width)
    {
    }

    private int vertex(Vec3d p)
    {
        points.add(p);
        return points.size() - 1;
    }

    private void face(int a, int b, int c, int d)
    {
        if (faces != null)
        {
            faces.add(new int[]{a, b, c, d});
        }
    }

    private void join(int[] from, int[] to, boolean thumbHole)
    {
        for (int j = 0; j < from.length; j++)
        {
            if (thumbHole && j >= 18)
            {
                continue;
            }
            int k = (j + 1) % from.length;
            face(from[j], from[k], to[k], to[j]);
        }
    }

    // A straight bind pose anchors the material flow to the length of the limb.
    private static XenoSkin bindPose()
    {
        Vec3d elbow = new Vec3d(0, XenoArm.FOREARM_LENGTH, 0);
        Vec3d shoulder = elbow.add(0, XenoArm.UPPER_LENGTH, 0);
        XenoArm.Frame frame = new XenoArm.Frame(new Vec3d(-1, 0, 0), new Vec3d(0, -1, 0), new Vec3d(0, 0, 1));
        XenoArm straight = new XenoArm(shoulder, elbow, Vec3d.ZERO, frame);
        XenoMotion.Pose pose = new XenoMotion.Pose(straight, frame, new XenoArm.Angles(0, 0, 0), 0, 0, 1, 0, 0, 0, 0, 1, 0);
        XenoHandMesh rest = new XenoHandMesh(Vec3d.ZERO, pose, 0, null, null, false);
        rest.cage();
        return new XenoSkin(rest.points, rest.faces);
    }

    private void cage()
    {
        int[] wrist = arm();
        int[] heel = palm(1.18, 3.72, 2.38);
        int[] base = palm(3.22, 4.69, 2.35);
        int[] pad = palm(5.42, 5.23, 2.08);
        int[] web = palm(7.37, 5.27, 1.49);
        join(wrist, heel, false);
        join(heel, base, true);
        join(base, pad, true);
        join(pad, web, false);
        thumb(new int[]{heel[18], heel[19], heel[0], base[0], pad[0], pad[19], pad[18], base[18]});

        int[] bridges = {web[19], bridge(web, 2), bridge(web, 4), bridge(web, 6), web[9]};
        for (int i = 0; i < XenoDigits.COUNT - 1; i++)
        {
            finger(socket(web, bridges, i), i);
        }
    }

    protected BufferBuilder.BuiltBuffer build(BufferBuilder buffer)
    {
        cage();
        buffer.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_TEXTURE_COLOR);
        SKIN.draw(buffer, points, origin, floor);
        return buffer.end();
    }

    private int bridge(int[] web, int j)
    {
        return vertex(points.get(web[j]).lerp(points.get(web[18 - j]), .5).add(hand.down().multiply(.4)));
    }

    private static int[] socket(int[] web, int[] bridges, int finger)
    {
        int j = finger * 2;
        return new int[]{web[j], web[j + 1], web[j + 2], bridges[finger + 1], web[16 - j], web[17 - j], web[18 - j], bridges[finger]};
    }

    // Two straight bones with rounded transitions at the carpus and the elbow.
    private Vec3d armCenter(double t)
    {
        Vec3d wrist = hand.wrist(), elbow = hand.arm().elbow(), shoulder = hand.arm().shoulder();
        if (t < .8)
        {
            Vec3d center = wrist.lerp(elbow, t);
            if (t >= .36)
            {
                return center;
            }
            Vec3d tangent = hand.arm().forearm().fingers().subtract(hand.down());
            double u = 1 - t / .36;
            return center.add(tangent.multiply(XenoArm.FOREARM_LENGTH * t * u * u));
        }
        if (t >= 1.2)
        {
            return elbow.lerp(shoulder, t - 1);
        }
        double u = (t - .8) / .4;
        Vec3d a = elbow.lerp(wrist, .2), b = elbow.lerp(shoulder, .2);
        return a.lerp(elbow, u).lerp(elbow.lerp(b, u), u);
    }

    private int[] arm()
    {
        Vec3d across = hand.across(), previous = hand.down();
        int[] prev = null, wrist = null;
        // Parallel transport, then progressively unwind the forearm rotation.
        // The wrist ring itself uses the exact same basis as the palm.
        for (int i = 0; i <= 32; i++)
        {
            double t = i / 16.;
            Vec3d center = armCenter(t);
            Vec3d along = i == 0 ? hand.down() : armCenter(t - .015).subtract(armCenter(t + .015)).normalize();
            if (along.lengthSquared() < .5)
            {
                along = previous;
            }
            across = XenoArm.transport(previous, along, across);
            previous = along;
            Vec3d palm = along.crossProduct(across);
            double roll = -hand.angles().roll() * ease(t);
            Vec3d u = across.multiply(Math.cos(roll)).add(palm.multiply(Math.sin(roll)));
            Vec3d v = along.crossProduct(u);
            double muscle = ease(t / .65);
            double elbow = ease((t - .65) / .35);
            double upper = ease((t - 1) / .48);
            double width = 3.04 + 2.54 * muscle - .84 * elbow + 1.86 * upper;
            double depth = 2.24 + 2.66 * muscle - .62 * elbow + 1.64 * upper;
            int[] row = new int[SIDES];
            for (int j = 0; j < SIDES; j++)
            {
                double a = (j - 9) * Math.PI / 10;
                double x = Math.cos(a), z = Math.sin(a);
                double ridge = .072 * x * z * muscle;
                row[j] = vertex(center.add(u.multiply(x * width * HAND_SCALE)).add(v.multiply((z + ridge) * depth * HAND_SCALE)));
            }
            if (prev == null)
            {
                wrist = row;
            } else
            {
                join(row, prev, false);
            }
            prev = row;
        }
        // Close the sleeve inside the shoulder mist for the reverse-depth pass.
        int mid = prev[19];
        for (int j = 0; j < 8; j++)
        {
            int next = j == 7 ? prev[9] : vertex(points.get(prev[j + 1]).lerp(points.get(prev[17 - j]), .5));
            face(prev[j + 1], prev[j], mid, next);
            face(next, mid, prev[18 - j], prev[17 - j]);
            mid = next;
        }
        return wrist;
    }

    private int[] palm(double y, double width, double depth)
    {
        int[] row = new int[SIDES];
        for (int j = 0; j < SIDES; j++)
        {
            int column = j <= 8 ? j : j == 9 ? 8 : Math.max(0, 18 - j);
            double x = .25 * column - 1;
            double z = j == 9 || j == 19 ? 0 : j < 9 ? -1 : 1;
            double arch = 1 - .21 * x * x;
            double knuckle = ease((y - 5.) / 2.) * (.27 - .55 * x * x - .22 * x);
            row[j] = vertex(hand.local(x * width, y + knuckle, z * depth * arch + .19 * x * x));
        }
        return row;
    }

    private XenoDigits.ContactData contact(int digit)
    {
        return contacts == null ? XenoDigits.ContactData.NONE : contacts[digit];
    }

    private void finger(int[] socket, int index)
    {
        XenoDigits digit = XenoDigits.digit(index + 1);
        double x = digit.x(), length = digit.length(), radius = digit.radius();
        double point = index == 0 ? hand.point() : 0;
        // The little finger leads the loose grip and opens last.
        double tuck = ease(hand.tuck() * 1.24 - .08 * (3 - index));
        double curl = MathHelper.lerp(tuck, hand.fist(), .17 + index * .044) * (1 - point);
        double rest = (.15 + index * .056 + .095 * Math.sin(time * 2.2 - index * .8)) * (1 - .47 * hand.sweep());
        XenoDigits.ContactData contact = contact(index + 1);
        double weight = contact.weight();
        double bend = rest * (1 - curl) * (1 - hand.flat()) * (1 - point) + hand.flat() * contact.bend();
        double fan = digit.spread() * (1 - curl) * (1 - .66 * hand.sweep() + .52 * hand.flat()) * (1 - point) * (1 - .64 * tuck);
        Vec3d joint = hand.local(x, digit.base(), 0);
        List<Ring> rings = new ArrayList<>();
        rings.add(new Ring(joint, radius));
        boolean gripping = hand.cup() > 0;
        XenoDigits.Chain plant = weight > 0 ? digit.plant(floor.world, contact, hand, index + 1) : null;
        Vec3d first = plant == null ? joint : plant.first();
        Vec3d second = plant == null ? joint : plant.second();
        Vec3d tip = plant == null ? joint : plant.tip();
        if (gripping)
        {
            // Curled pads meet the heel underneath the opposing thumb.
            double squeeze = hand.pressure();
            double side = x * (.84 - .088 * squeeze);
            double wrap = 1 - Math.abs(x) * .064;
            first = hand.aroundGrip(side, 4.37 - squeeze, -.83);
            second = hand.aroundGrip(side * .98, 3.05 - 1.48 * squeeze, (1.87 - .68 * squeeze) * wrap);
            tip = hand.aroundGrip(side * .93, 1.03 - 1.82 * squeeze, (2.02 - 1.63 * squeeze) * wrap);
            curl = 0;
        }
        joint = bone(rings, weight, joint, fan, bend * .4 + 1.31 * curl, length * XenoDigits.FIRST_RATIO, radius * .89, first);
        joint = bone(rings, weight, joint, fan * .77, bend * 1.48 + 2.95 * curl, length * XenoDigits.SECOND_RATIO, radius * .81, second);
        bone(rings, weight, joint, fan * .43, bend * 2.5 + 4.32 * curl, length * XenoDigits.TIP_RATIO, radius * (gripping ? .69 : XenoDigits.PAD_RATIO), tip);
        digit(socket, rings, hand.down(), hand.across());
    }

    private Vec3d bone(List<Ring> rings, double weight, Vec3d start, double side, double angle, double length, double r, Vec3d posedJoint)
    {
        Vec3d dir = hand.down().multiply(Math.cos(angle)).add(hand.palm().multiply(Math.sin(angle))).add(hand.across().multiply(side)).normalize();
        double wrap = hand.cup();
        if (wrap > 0)
        {
            double order = start.subtract(hand.wrist()).dotProduct(hand.across()) / (4 * HAND_SCALE);
            wrap = ease(wrap + .18 * order * Math.sin(Math.PI * wrap) * (wrappingOut ? -1 : 1));
        }
        Vec3d target = dir.multiply(length * HAND_SCALE).lerp(posedJoint.subtract(start), Math.max(weight, wrap));
        // Constrain each hinge relative to the preceding phalanx, including
        // intermediate grip frames where Cartesian interpolation can fold a
        // distal joint backwards or shrink it into the preceding knuckle.
        int joint = rings.size() / 2;
        Vec3d parent = joint == 0 ? hand.down() : start.subtract(rings.get(rings.size() - 2).center);
        double from = Math.atan2(parent.dotProduct(hand.palm()), parent.dotProduct(hand.down()));
        double to = Math.atan2(target.dotProduct(hand.palm()), target.dotProduct(hand.down()));
        double delta = Math.atan2(Math.sin(to - from), Math.cos(to - from));
        double pitch = from + MathHelper.clamp(delta, joint == 0 ? -.58 * weight : 0, FLEXION[joint]);
        double span = length * HAND_SCALE;
        double fan = MathHelper.clamp(target.normalize().dotProduct(hand.across()), -.5, .5);
        Vec3d end = start.add(hand.down().multiply(Math.cos(pitch)).add(hand.palm().multiply(Math.sin(pitch))).multiply(span * Math.sqrt(1 - fan * fan))).add(hand.across().multiply(span * fan));
        rings.add(new Ring(start.lerp(end, .52), .5 * (rings.get(rings.size() - 1).width + r)));
        rings.add(new Ring(end, r));
        return end;
    }

    private void thumb(int[] socket)
    {
        XenoDigits thumb = XenoDigits.digit(0);
        double curl = MathHelper.lerp(hand.tuck(), hand.fist(), .36);
        XenoDigits.ContactData contact = contact(0);
        double wave = Math.sin(time * 1.7) * .35 + 2.3 * hand.flat() * contact.bend();
        double cup = hand.cup();
        if (cup > 0)
        {
            cup = 1 - Math.pow(1 - cup, 2.25);
        }
        double weight = contact.weight();
        XenoDigits.Chain chain = weight > 0 ? thumb.plant(floor.world, contact, hand, 0) : null;
        double squeeze = hand.pressure();
        List<Ring> rings = new ArrayList<>();
        rings.add(new Ring(hand.local(thumb.x(), thumb.base(), 1.5).lerp(hand.local(-4.35, 4.45, 3.55), curl).lerp(hand.aroundGrip(-4.4, -1.35, -.95), cup), thumb.radius()));
        thumbBone(
            rings,
            hand.local(-7.48, 6, 2.4 - 1.4 * hand.flat()).lerp(chain == null ? hand.wrist() : chain.first(), weight).lerp(hand.local(-3.2, 6.59, 5.04), curl).lerp(hand.aroundGrip(-3.15 + .38 * squeeze, -.52, .91), cup),
            XenoDigits.THUMB_FIRST,
            1.41
        );
        thumbBone(
            rings,
            hand.local(-8.2, 7.2, 3.1 - 2.1 * hand.flat()).lerp(chain == null ? hand.wrist() : chain.second(), weight).lerp(hand.local(-2.15, 7.05, 5.62), curl).lerp(hand.aroundGrip(-1.87 + .58 * squeeze, -.27, 1.69 - .15 * squeeze), cup),
            XenoDigits.THUMB_SECOND,
            1.22
        );
        thumbBone(
            rings,
            hand.local(-8.77, 8.9, 4.13 + wave - 3 * hand.flat()).lerp(chain == null ? hand.wrist() : chain.tip(), weight).lerp(hand.local(.14, 7.34, 5.3), curl).lerp(hand.aroundGrip(.73 + .76 * squeeze, .98 + .58 * squeeze, 1.76 - .16 * squeeze), cup),
            XenoDigits.THUMB_TIP,
            XenoDigits.THUMB_PAD
        );
        digit(socket, rings, hand.frame().thumb(), hand.palm().negate());
    }

    private static void thumbBone(List<Ring> rings, Vec3d target, double length, double radius)
    {
        Vec3d base = rings.get(rings.size() - 1).center;
        rings.add(new Ring(base.add(target.subtract(base).normalize().multiply(length * HAND_SCALE)), radius));
    }

    // Rounded tips use four quads and one shared pole.
    private void digit(int[] socket, List<Ring> rings, Vec3d forward, Vec3d side)
    {
        int[] previous = socket;
        int end = rings.size() - 1;
        for (int i = 0; i <= end + 1; i++)
        {
            Ring r = rings.get(Math.min(i, end));
            double radius = r.width * HAND_SCALE;
            Vec3d center = r.center;
            if (i <= end)
            {
                Vec3d a = i == 0 ? points.get(socket[3]).lerp(points.get(socket[7]), .5) : rings.get(i - 1).center;
                Vec3d b = rings.get(Math.min(i + 1, end)).center;
                Vec3d tangent = b.subtract(a).normalize();
                if (tangent.lengthSquared() > .5)
                {
                    side = XenoArm.transport(forward, tangent, side);
                    forward = tangent;
                }
            } else
            {
                center = center.add(forward.multiply(.69 * radius));
                radius *= .73;
            }
            Vec3d up = forward.crossProduct(side);
            int[] row = new int[8];
            for (int j = 0; j < 8; j++)
            {
                double a = (j - 3) * Math.PI / 4;
                row[j] = vertex(center.add(side.multiply(Math.cos(a) * radius * 1.06)).add(up.multiply(Math.sin(a) * radius)));
            }
            join(previous, row, false);
            previous = row;
        }
        Ring tip = rings.get(end);
        int pole = vertex(tip.center.add(forward.multiply(tip.width * HAND_SCALE * 1.12)));
        for (int i = 0; i < 8; i += 2)
        {
            face(previous[i], previous[i + 1], previous[(i + 2) % 8], pole);
        }
    }
}

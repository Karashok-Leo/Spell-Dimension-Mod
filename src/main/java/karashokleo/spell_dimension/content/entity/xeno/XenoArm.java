package karashokleo.spell_dimension.content.entity.xeno;

import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * The right arm uses a world-space frame fixed to the torso.
 */
public record XenoArm(Vec3d shoulder, Vec3d elbow, Vec3d wrist, Frame forearm)
{
    // Wrist to longest fingertip is about 24 blocks in the open hand.
    public static final double UPPER_LENGTH = 42;
    public static final double FOREARM_LENGTH = 34;
    private static final Vec3d DOWN = new Vec3d(0, -1, 0);
    private static final Vec3d HEAD = XenoMotion.SKY_RAY.multiply(-1, 0, -1).normalize();

    // The giant lies face down with its head towards the arena. Right x chest = head.
    protected record Torso(Vec3d right, Vec3d chest, Vec3d head)
    {
    }

    protected static final Torso TORSO_BASIS = new Torso(DOWN.crossProduct(HEAD), DOWN, HEAD);
    // Fixed offset between a hand rig and its world portal.
    // All spectators see the same pose.
    public static final Vec3d MOUTH = XenoMotion.SKY_RAY.multiply(66).add(0, XenoEyeGeometry.EYE_HEIGHT - XenoSite.OPENING_HEIGHT, 0);
    private static final Vec3d REST_REACH = XenoMotion.SKY_RAY.negate();
    public static final float HALF_WIDTH = 37;
    public static final float HALF_HEIGHT = 14;
    // The animated lips can move freely outside this inscribed ellipse.
    public static final double CLEAR_WIDTH_RATIO = .62;
    public static final double CLEAR_HEIGHT_RATIO = .86;
    public static final double CLEAR_X = HALF_WIDTH * CLEAR_WIDTH_RATIO;
    public static final double CLEAR_Y = HALF_HEIGHT * CLEAR_HEIGHT_RATIO;
    public static final Vec3d GATE_RIGHT = new Vec3d(REST_REACH.z, 0, -REST_REACH.x).normalize();
    public static final Vec3d GATE_UP = REST_REACH.crossProduct(GATE_RIGHT);
    private static final Vec3d ELBOW_POLE = TORSO_BASIS.right.multiply(.84).subtract(TORSO_BASIS.head.multiply(.64)).subtract(TORSO_BASIS.chest.multiply(.24));
    private static final Vec3d OUTWARD = reject(ELBOW_POLE, REST_REACH);
    private static final Vec3d FORWARD = HEAD.subtract(TORSO_BASIS.right.multiply(.68)).normalize();
    private static final Vec3d THUMB = FORWARD.crossProduct(DOWN);

    private static Vec3d reject(Vec3d vector, Vec3d axis)
    {
        return vector.subtract(axis.multiply(vector.dotProduct(axis))).normalize();
    }

    // Shortest rotation between unit axes, applied to a vector perpendicular to 'from'.
    // Transport the bind pole instead of re-picking a side at vertical or collinear goals.
    public static Vec3d transport(Vec3d from, Vec3d to, Vec3d side)
    {
        double denominator = 1 + from.dotProduct(to);
        if (denominator < 1.e-6)
        {
            return reject(side, to);
        }
        return side.subtract(from.add(to).multiply(side.dotProduct(to) / denominator)).normalize();
    }

    // Smoothly limit lateral displacement without changing the distance
    // along the portal normal. Leave room for the thickest sleeve ring.
    private static Vec3d guide(Vec3d v, double rx, double ry)
    {
        double x = v.dotProduct(GATE_RIGHT), y = v.dotProduct(GATE_UP);
        double r = Math.hypot(x / rx, y / ry);
        double scale = r <= .65 ? 1 : (.65 + .35 * Math.tanh((r - .65) / .35)) / r;
        return GATE_RIGHT.multiply(x * scale).add(GATE_UP.multiply(y * scale));
    }

    protected static XenoArm solve(Vec3d opening, Vec3d goal, double travel, Vec3d drive, double lead, double clearance)
    {
        Vec3d mouth = opening.add(MOUTH);
        Vec3d delta = goal.subtract(mouth);
        // Keep the pole on the chest side even for a command above the slit.
        // The hidden shoulder can follow a remote lock without stretching either bone.
        double depth = delta.dotProduct(REST_REACH);
        Vec3d aim = delta.add(REST_REACH.multiply(Math.max(0, 32 - depth)));
        Vec3d axis = REST_REACH.lerp(aim.normalize(), XenoMotion.ease(travel)).normalize();
        Vec3d pole = transport(REST_REACH, axis, OUTWARD);
        double f = FOREARM_LENGTH, u = UPPER_LENGTH;
        // Soften the last few blocks of extension before the elbow locks.
        double excess = aim.length() - (f + u - 1);
        double d = f + u - 1 + .5 * (excess - Math.hypot(excess, 5));
        double contact = Math.acos(MathHelper.clamp((d * d - u * u - f * f) / (2 * u * f), -1, 1));

        // Lead with the fingertips through the opening. Load the elbow behind
        // them, then extend while the forearm swings down into the reach plane.
        double unfold = XenoMotion.ease((travel - .24) / .76);
        double swing = MathHelper.lerp(XenoMotion.ease((travel - .14) / .86), .16, Math.atan2(u * Math.sin(contact), f + u * Math.cos(contact)));
        Vec3d fore = axis.multiply(Math.cos(swing)).subtract(pole.multiply(Math.sin(swing)));
        Vec3d offset = REST_REACH.multiply(-27).lerp(delta, travel);
        double advance = offset.dotProduct(REST_REACH);
        Vec3d lateral = offset.subtract(REST_REACH.multiply(advance));
        // Align the wrist before crossing. Release the lateral guide once
        // the wrist and heel are clear, so attack anchors remain exact.
        lateral = guide(lateral, 8, 3).lerp(lateral, XenoMotion.ease((advance - 5) / 19));
        Vec3d wrist = mouth.add(REST_REACH.multiply(advance)).add(lateral);
        // Steer from the elbow, before solving the hand offset. Carry the
        // hidden shoulder with it, leaving both segments at their bind length.
        double steer = lead * unfold;
        fore = fore.lerp(drive, steer).normalize();
        // Project the preferred elbow onto the transverse clearance, then
        // solve the missing axial component on the fixed forearm sphere.
        // advance - f is a lower bound on elbow depth for every orientation.
        double free = Math.max(0, advance - f);
        // Once even the back of the wrist sphere is through the tear the
        // elbow can drop below its lip to deliver a side-of-fist blow.
        double swingRoom = clearance * free * free;
        Vec3d radial = guide(lateral.subtract(fore.multiply(f)), 8 + free, 2.4 + .58 * free + swingRoom);
        Vec3d side = lateral.subtract(radial);
        double span = side.length();
        if (span > f * .84)
        {
            side = side.multiply(f * (.84 + .14 * Math.tanh((span / f - .84) / .14)) / span);
        }
        fore = side.add(REST_REACH.multiply(Math.sqrt(f * f - side.lengthSquared()))).multiply(1 / f);
        // Reserve two blocks behind the plane for the shoulder. Limit
        // elbow swing on the wrist sphere, never shorten a bone to fit.
        Vec3d toWrist = wrist.subtract(mouth);
        double distance = toWrist.length();
        if (distance > f)
        {
            Vec3d axisToWrist = toWrist.multiply(1 / distance);
            double cosine = fore.dotProduct(axisToWrist);
            double limit = (distance * distance + f * f - (u - 2) * (u - 2)) / (2 * distance * f);
            if (cosine < limit)
            {
                double c = Math.min(1, limit);
                Vec3d tangent = reject(fore, axisToWrist);
                fore = axisToWrist.multiply(c).add(tangent.multiply(Math.sqrt(1 - c * c))).normalize();
            }
        }
        Vec3d elbow = wrist.subtract(fore.multiply(f));
        // Guide the upper arm through the portal and fold it towards the torso.
        Vec3d reach = elbow.subtract(mouth);
        double exposed = reach.dotProduct(REST_REACH);
        Vec3d upper = reach.add(REST_REACH.multiply(Math.max(0, 12 - exposed))).normalize();
        upper = upper.lerp(REST_REACH.add(pole.multiply(1.6)).normalize(), XenoMotion.ease((-exposed - 9) / 20)).normalize();
        Vec3d shoulder = elbow.subtract(upper.multiply(u));
        Vec3d thumb = transport(FORWARD, fore, THUMB);
        return new XenoArm(shoulder, elbow, wrist, new Frame(thumb, fore, thumb.crossProduct(fore)));
    }

    /**
     * Right-handed columns. With fingers pointing up and palm towards us the thumb is on our right.
     */
    public record Frame(Vec3d thumb, Vec3d fingers, Vec3d palm)
    {
        public Frame
        {
            if (!(thumb.dotProduct(fingers.crossProduct(palm)) > .99999))
            {
                throw new IllegalArgumentException("Invalid right-hand frame");
            }
        }

        // Cage columns run from the index to the little finger.
        protected Vec3d offset(Vec3d local)
        {
            return fingers.multiply(local.y).add(palm.multiply(local.z)).subtract(thumb.multiply(local.x)).multiply(XenoMotion.HAND_SCALE);
        }

        public Angles point(Vec3d direction, double roll)
        {
            double x = direction.dotProduct(thumb), z = direction.dotProduct(palm);
            double radial = x * Math.cos(roll) - z * Math.sin(roll);
            double inward = z * Math.cos(roll) + x * Math.sin(roll);
            return new Angles(roll, Math.atan2(inward, Math.max(.01, direction.dotProduct(fingers))), Math.asin(MathHelper.clamp(radial, -1, 1)));
        }

        // Supinate around the forearm axis until the thumb points up.
        // The metacarpals continue straight along the radius and ulna.
        public Angles hammer()
        {
            return new Angles(Math.atan2(-palm.y, thumb.y), 0, 0);
        }

        public Angles face(Vec3d normal, double deviation)
        {
            double x = normal.dotProduct(thumb), z = normal.dotProduct(palm);
            // Axial goals have no defined roll. Ease into the neutral frame
            // there instead of choosing opposing quarter turns either side.
            double roll = Math.atan2(x, Math.max(.26, z));
            return new Angles(roll, Math.atan2(-normal.dotProduct(fingers), Math.hypot(x, z)), deviation);
        }

        protected Frame rotate(Angles angles)
        {
            double r = angles.roll, f = angles.flexion, d = angles.deviation;
            Vec3d radial = thumb.multiply(Math.cos(r)).subtract(palm.multiply(Math.sin(r)));
            Vec3d inward = palm.multiply(Math.cos(r)).add(thumb.multiply(Math.sin(r)));
            Vec3d bent = fingers.multiply(Math.cos(f)).add(inward.multiply(Math.sin(f)));
            Vec3d normal = inward.multiply(Math.cos(f)).subtract(fingers.multiply(Math.sin(f)));
            return new Frame(radial.multiply(Math.cos(d)).subtract(bent.multiply(Math.sin(d))), bent.multiply(Math.cos(d)).add(radial.multiply(Math.sin(d))), normal);
        }
    }

    /**
     * Forearm rotation, wrist flexion/extension, then radial/ulnar deviation, all in radians.
     */
    public record Angles(double roll, double flexion, double deviation)
    {
        public Angles
        {
            roll = MathHelper.clamp(roll, Math.toRadians(-78), Math.toRadians(82));
            flexion = MathHelper.clamp(flexion, Math.toRadians(-65), Math.toRadians(76));
            deviation = MathHelper.clamp(deviation, Math.toRadians(-30), Math.toRadians(20));
        }

        public Angles lerp(Angles to, double weight)
        {
            return new Angles(MathHelper.lerp(weight, roll, to.roll), MathHelper.lerp(weight, flexion, to.flexion), MathHelper.lerp(weight, deviation, to.deviation));
        }
    }
}

package karashokleo.spell_dimension.client.render;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.render.*;
import net.minecraft.util.math.MathHelper;
import org.joml.Matrix4f;

import java.util.Random;

import static karashokleo.spell_dimension.client.render.SingularityRenderer.smooth;
import static karashokleo.spell_dimension.content.entity.SingularityEntity.*;

final class SingularityDebris
{
    private static final int STONES = 32;
    private static final int STREAKS = 112;
    private static final int[] ROCK = {0x433745, 0x766071, 0x30283b, 0x221e32, 0xa17865, 0x4b4055};
    private static final int[] BASALT = {0x41385b, 0x70628b, 0x241c36, 0x191528, 0xab8091, 0x383053};

    static void draw(Matrix4f model, long seed, float age, float scale, float wave, float burst, boolean pixel)
    {
        Random random = new Random(seed);
        BufferBuilder buffer = Tessellator.getInstance().getBuffer();
        Matrix4f m = new Matrix4f();
        float contraction = 1 - smooth(COLLAPSE, BURST, age);
        RenderSystem.depthMask(true);
        buffer.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        for (int i = 0; i < STONES + STREAKS; ++i)
        {
            if (i == STONES)
            {
                BufferRenderer.drawWithGlobalProgram(buffer.end());
                RenderSystem.depthMask(false);
                RenderSystem.disableCull();
                buffer.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
            }
            boolean stone = i < STONES;
            float azimuth = random.nextFloat() * MathHelper.TAU;
            float slope = (random.nextFloat() - .5f) * (stone ? .9f : 1.6f);
            float span = random.nextFloat();
            float phase = random.nextFloat();
            float period = stone ? 42 + 24 * span : 18 + 22 * span;
            float cycle = phase + age / period;
            float t = cycle - (int) cycle;
            float angle = azimuth + 2 * t * t + 1.9f * (1 - contraction);
            float distance = MathHelper.lerp(t * t, 6.7f + span * 2.3f, scale * 1.55f) * contraction;
            float size = smooth(0, 12, age) * smooth(0, .18f, t) * (1 - smooth(.84f, 1, t)) * contraction;
            if (age >= BURST)
            {
                if (stone) continue;
                angle = azimuth;
                distance = wave * (.65f + .35f * span);
                size = 1 - smooth(.08f, .9f, burst);
            }
            if (size < .01f) continue;
            m.set(model).rotateY(-angle).rotateZ(slope).translate(distance, 0, 0);
            if (stone)
            {
                float width = size * (.066f + .133f * phase);
                m.rotateY((1 - t) * MathHelper.sin(age * .08f + phase * 6)).rotateX(age * (.06f + span * .13f))
                    .scale(width * (1 + 1.8f * t * t), width, width * .83f);
                rock(buffer, m, pixel, t);
                // The cooler trailing end fractures as the tidal stretch increases.
                m.translate(1.05f + t * t, span - .5f, phase - .5f).scale(.44f);
                rock(buffer, m, pixel, t * .62f);
            } else
            {
                int color = i % 3 == 0 ? 0xffb157 : i % 3 == 1 ? 0xa4caff : 0xffefd4;
                float length = size * (.18f + 1.9f * t * t) * (.45f + span);
                if (age < BURST)
                    m.rotateY(.85f - .56f * t);
                else
                    m.rotateY(MathHelper.PI);
                float width = (pixel ? .041f : .026f) * size;
                for (int axis = 0; axis < 2; axis++)
                {
                    if (pixel)
                    {
                        for (int j = 0; j < 3; j++)
                            streak(buffer, m, j * length * .3f, (.22f + j * .3f) * length,
                                width, width, color, 240 - j * 70, 240 - j * 70);
                    } else
                    {
                        streak(buffer, m, 0, length, width * 3, 0, color, 66, 0);
                        streak(buffer, m, 0, length, width, 0, color, 252, 0);
                    }
                    m.rotateX(MathHelper.HALF_PI);
                }
            }
        }
        BufferRenderer.drawWithGlobalProgram(buffer.end());
    }

    private static void streak(BufferBuilder b, Matrix4f m, float from, float to, float w, float end,
                               int color, int head, int tail)
    {
        vertex(b, m, from, -w, 0, color, head);
        vertex(b, m, to, -end, 0, color, tail);
        vertex(b, m, to, end, 0, color, tail);
        vertex(b, m, from, w, 0, color, head);
    }

    private static void rock(BufferBuilder b, Matrix4f m, boolean pixel, float heat)
    {
        int[] shades = pixel ? BASALT : ROCK;
        float tip = pixel ? 1 : .68f;
        float base = pixel ? 1 : .72f;
        int hot = heat > .78f ? 0xffbe72 : heat > .58f ? 0xc66036 : shades[4];
        for (int i = 0; i < 4; ++i)
        {
            int edge = !pixel && i != 2 && heat > .58f ? hot : shades[i];
            vertex(b, m, -1, -tip, tip, edge, 255);
            vertex(b, m, base, -1, 1, shades[i], 255);
            vertex(b, m, base, 1, 1, shades[i], 255);
            vertex(b, m, -1, tip, tip, edge, 255);
            m.rotateX(MathHelper.HALF_PI);
        }
        for (int i = 0; i < 2; ++i)
        {
            float x = i == 0 ? -1 : base;
            float r = i == 0 ? tip : 1;
            float y = i == 0 ? -r : r;
            int color = i == 0 ? hot : shades[5];
            vertex(b, m, x, -y, -r, color, 255);
            vertex(b, m, x, y, -r, color, 255);
            vertex(b, m, x, y, r, color, 255);
            vertex(b, m, x, -y, r, color, 255);
        }
    }

    private static void vertex(BufferBuilder b, Matrix4f m, float x, float y, float z, int rgb, int alpha)
    {
        b.vertex(m, x, y, z).color(rgb >> 16, (rgb >> 8) & 255, rgb & 255, alpha).next();
    }
}

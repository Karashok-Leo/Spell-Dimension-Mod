package karashokleo.spell_dimension.client.render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import karashokleo.spell_dimension.SpellDimension;
import karashokleo.spell_dimension.content.entity.SingularityEntity;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.CoreShaderRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.ShaderProgram;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.render.*;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static karashokleo.spell_dimension.content.entity.SingularityEntity.*;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

public final class SingularityRenderer
{
    private static final List<SingularityEntity> ACTIVE = new ArrayList<>();
    private static ShaderProgram lens;
    private static SimpleFramebuffer scene;
    private static boolean pixel;

    public static void register()
    {
        CoreShaderRegistrationCallback.EVENT.register(context ->
            context.register(SpellDimension.modLoc("singularity"), VertexFormats.POSITION, shader -> lens = shader));

        ClientCommandRegistrationCallback.EVENT.register((dispatcher, registry) ->
        {
            var command = literal("singularitystyle");
            for (String style : List.of("3d", "pixel"))
            {
                command.then(literal(style).executes(ctx ->
                {
                    pixel = style.equals("pixel");
                    ctx.getSource().sendFeedback(Text.translatable("spell.spell-dimension.singularity.name")
                        .append(pixel ? " · Pixel" : " · 3D"));
                    return 1;
                }));
            }
            dispatcher.register(command);
        });

        ClientEntityEvents.ENTITY_LOAD.register((entity, world) ->
        {
            if (entity instanceof SingularityEntity hole)
                ACTIVE.add(hole);
        });
        ClientEntityEvents.ENTITY_UNLOAD.register((entity, world) ->
        {
            if (entity instanceof SingularityEntity hole)
                ACTIVE.remove(hole);
        });
        WorldRenderEvents.END.register(SingularityRenderer::render);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() ->
        {
            ACTIVE.clear();
            releaseScene();
        }));
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> releaseScene());
    }

    private static void releaseScene()
    {
        if (scene != null)
        {
            scene.delete();
            scene = null;
        }
    }

    private static void render(WorldRenderContext context)
    {
        if (!ACTIVE.isEmpty())
            ACTIVE.removeIf(hole -> hole.isRemoved() || hole.getWorld() != context.world());
        if (ACTIVE.isEmpty() || lens == null)
        {
            releaseScene();
            return;
        }

        Vec3d camera = context.camera().getPos();
        // Composite back to front. Each nearer lens can refract the previous one.
        ACTIVE.sort(Comparator.comparingDouble((SingularityEntity e) -> e.squaredDistanceTo(camera)).reversed());
        for (SingularityEntity hole : ACTIVE)
        {
            if (!context.frustum().isVisible(hole.getVisibilityBoundingBox()))
                continue;

            float age = hole.getEffectAge(context.tickDelta());
            if (age <= 0 || age >= LIFETIME)
                continue;
            draw(context, hole, hole.getPos().subtract(camera), age);
        }
    }

    private static void draw(WorldRenderContext context, SingularityEntity hole, Vec3d center, float age)
    {
        Framebuffer main = MinecraftClient.getInstance().getFramebuffer();
        Matrix4f view = context.matrixStack().peek().getPositionMatrix();
        Matrix4f clip = new Matrix4f(context.projectionMatrix()).mul(view);
        int activeTexture = GlStateManager._getActiveTexture();
        RenderSystem.activeTexture(GL13.GL_TEXTURE1);
        int texture1 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        RenderSystem.activeTexture(GL13.GL_TEXTURE0);
        int texture0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        boolean blending = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean culling = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        int srcRgb = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        int dstRgb = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        int srcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        int dstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        boolean writing = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean testing = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        ShaderProgram previous = RenderSystem.getShader();
        try
        {
            float yaw = hole.getYaw() * MathHelper.RADIANS_PER_DEGREE;
            float seed = (hole.getUuid().hashCode() & 65535) / 65536f;
            float growth = smooth(0, FORMATION, age);
            float collapse = smooth(COLLAPSE, BURST, age);
            float scale = growth * (1 - collapse) * (1 + 0.035f * MathHelper.sin(age * 0.18f));
            float burst = Math.max(0, (age - BURST) / (LIFETIME - BURST));
            float radius = age >= BURST ? Math.max(.001f, waveRadius(age)) : 0;
            RenderSystem.enableDepthTest();
            if (scene == null || scene.textureWidth != main.textureWidth || scene.textureHeight != main.textureHeight)
            {
                releaseScene();
                scene = new SimpleFramebuffer(main.textureWidth, main.textureHeight, true, MinecraftClient.IS_SYSTEM_MAC);
                scene.setTexFilter(GL11.GL_LINEAR);
                main.beginWrite(false);
            }

            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShader(GameRenderer::getPositionColorProgram);
            Matrix4f model = new Matrix4f(view).translate(center.toVector3f()).rotateY(-yaw);
            SingularityDebris.draw(model, hole.getUuid().getLeastSignificantBits(), age, scale, radius, burst, pixel);

            // Never sample attachments being drawn into. Copying depth as a texture also
            // works with packs that replace the world's depth buffer with a float texture.
            copy(scene.getColorAttachment());
            copy(scene.getDepthAttachment());
            RenderSystem.depthMask(false);
            lens.addSampler("Scene", scene.getColorAttachment());
            lens.addSampler("Depth", scene.getDepthAttachment());
            lens.getUniformOrDefault("Clip").set(clip);
            lens.getUniformOrDefault("InverseClip").set(new Matrix4f(clip).invert());
            lens.getUniformOrDefault("Center").set(center.toVector3f());
            lens.getUniformOrDefault("Orbit").set(yaw, age / 20f, seed, pixel ? 1f : 0f);
            lens.getUniformOrDefault("Phase").set(scale, collapse, radius, burst);
            BufferBuilder buffer = Tessellator.getInstance().getBuffer();
            buffer.begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION);
            buffer.vertex(-1, -1, -1).next();
            buffer.vertex(1, -1, -1).next();
            buffer.vertex(1, 1, -1).next();
            buffer.vertex(-1, 1, -1).next();
            lens.bind();
            try
            {
                BufferRenderer.draw(buffer.end());
            } finally
            {
                lens.unbind();
            }
        } finally
        {
            RenderSystem.setShader(() -> previous);
            RenderSystem.depthMask(writing);
            if (culling)
                RenderSystem.enableCull();
            if (!testing)
                RenderSystem.disableDepthTest();
            RenderSystem.blendFuncSeparate(srcRgb, dstRgb, srcAlpha, dstAlpha);
            if (blending)
                RenderSystem.enableBlend();
            else
                RenderSystem.disableBlend();
            RenderSystem.activeTexture(GL13.GL_TEXTURE1);
            RenderSystem.bindTexture(texture1);
            RenderSystem.activeTexture(GL13.GL_TEXTURE0);
            RenderSystem.bindTexture(texture0);
            RenderSystem.activeTexture(activeTexture);
        }
    }

    private static void copy(int texture)
    {
        RenderSystem.bindTexture(texture);
        GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, scene.textureWidth, scene.textureHeight);
    }

    static float smooth(float start, float end, float age)
    {
        float t = MathHelper.clamp((age - start) / (end - start), 0, 1);
        return t * t * (3 - 2 * t);
    }
}

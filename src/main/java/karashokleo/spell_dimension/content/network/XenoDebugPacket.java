package karashokleo.spell_dimension.content.network;

import dev.xkmc.l2serial.network.SerialPacketC2S;
import dev.xkmc.l2serial.network.SerialPacketS2C;
import dev.xkmc.l2serial.serialization.SerialClass;
import karashokleo.spell_dimension.client.screen.XenoDebuggerScreen;
import karashokleo.spell_dimension.content.entity.xeno.XenoEntity;
import karashokleo.spell_dimension.content.entity.xeno.move.XenoMove;
import karashokleo.spell_dimension.content.entity.xeno.move.XenoMoves;
import karashokleo.spell_dimension.content.entity.xeno.move.XenoPlay;
import karashokleo.spell_dimension.content.item.XenoDebuggerItem;
import karashokleo.spell_dimension.init.AllItems;
import karashokleo.spell_dimension.init.AllPackets;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import org.jetbrains.annotations.Nullable;

import static karashokleo.spell_dimension.content.entity.xeno.move.XenoPlay.PATH_RANGE;

// The server picks the nearest encounter both when opening the menu and when accepting a click.
@SerialClass
public record XenoDebugPacket(Operation operation, int entityId, @Nullable XenoDebugMove debugMove) implements SerialPacketC2S, SerialPacketS2C
{
    private static final int TARGET_REACH = 6;
    public static final int NO_BOSS = -1;

    public enum Operation
    {
        MENU, OPEN, SPAWN, REMOVE, TARGET, CLEAR, NORMAL, LOOP
    }

    @Override
    public void handle(ServerPlayerEntity player)
    {
        if (operation == null || (operation == Operation.LOOP) != (debugMove != null) || operation == Operation.OPEN || !player.isAlive() || player.isSpectator() || !player.isHolding(AllItems.XENO_DEBUGGER))
        {
            return;
        }
        if (!player.hasPermissionLevel(2))
        {
            player.sendMessage(Text.literal("You need operator permission to use the Xeno Debugger."), true);
            return;
        }
        XenoEntity boss = XenoDebuggerItem.nearest(player);
        if (operation == Operation.MENU)
        {
            AllPackets.toClientPlayer(player, new XenoDebugPacket(Operation.OPEN, boss == null ? NO_BOSS : boss.getId(), null));
            return;
        }
        if (operation == Operation.SPAWN)
        {
            if (boss == null && entityId == NO_BOSS)
            {
                XenoEntity.spawn(player.getServerWorld(), player.getPos());
            }
            return;
        }
        if (boss == null || operation != Operation.TARGET && boss.getId() != entityId)
        {
            player.sendMessage(Text.literal("No valid Xeno found within " + PATH_RANGE + " blocks."), true);
            return;
        }
        switch (operation)
        {
            case TARGET -> selectTarget(player, boss);
            case REMOVE -> boss.discard();
            case CLEAR -> boss.clearTarget();
            case NORMAL -> boss.resumeNormal();
            case LOOP ->
            {
                if (!boss.hasTarget())
                {
                    player.sendMessage(Text.literal("Sneak and right-click to select a target first."), true);
                } else
                {
                    try
                    {
                        boss.playMove(resolve(debugMove), XenoPlay.loop());
                    } catch (IllegalArgumentException invalid)
                    {
                        player.sendMessage(Text.literal(invalid.getMessage()), true);
                    }
                }
            }
        }
    }

    private static XenoMove resolve(XenoDebugMove debugMove)
    {
        return switch (debugMove)
        {
            case EYE_ROAM -> XenoMoves.EYE_ROAM;
            case EYE_STARE -> XenoMoves.EYE_STARE;
            case EYE_BEAM -> XenoMoves.EYE_BEAM;
            case EYE_BLINK_BURST -> XenoMoves.EYE_BLINK_BURST;
            case HOVER -> XenoMoves.HOVER;
            case SLAM -> XenoMoves.SLAM;
            case SWEEP -> XenoMoves.SWEEP;
            case PALM_SLAP -> XenoMoves.PALM_SLAP;
            case GRAB -> XenoMoves.GRAB;
            case FINGER_SLASH -> XenoMoves.FINGER_SLASH;
            case PALM_LASER -> XenoMoves.PALM_LASER;
            case CLAW_DRAG -> XenoMoves.CLAW_DRAG;
        };
    }

    private void selectTarget(ServerPlayerEntity player, XenoEntity boss)
    {
        if (player.getServerWorld().getEntityById(entityId) instanceof LivingEntity target && boss.canEngage(target) && (target == player || player.squaredDistanceTo(target) <= TARGET_REACH * TARGET_REACH && player.canSee(target)))
        {
            boss.setTarget(target);
        } else
        {
            player.sendMessage(Text.literal("Invalid or out-of-range target."), true);
        }
    }

    @Environment(EnvType.CLIENT)
    @Override
    public void handle(ClientPlayerEntity player)
    {
        if (operation == Operation.OPEN && debugMove == null && player.isHolding(AllItems.XENO_DEBUGGER))
        {
            MinecraftClient.getInstance().setScreen(new XenoDebuggerScreen(entityId));
        }
    }
}

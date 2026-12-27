package karashokleo.spell_dimension.client.screen;

import karashokleo.spell_dimension.content.network.XenoDebugMove;
import karashokleo.spell_dimension.content.network.XenoDebugPacket;
import karashokleo.spell_dimension.init.AllPackets;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Comparator;

public final class XenoDebuggerScreen extends Screen
{
    private static final XenoDebugMove[] MOVES = Arrays.stream(XenoDebugMove.values())
        .filter(entry -> entry.move.rules().debugVisible())
        .sorted(Comparator.comparingInt(entry -> entry.move.rules().sortKey()))
        .toArray(XenoDebugMove[]::new);
    private static final int BUTTON_WIDTH = 140;
    private static final int COLUMN_STEP = BUTTON_WIDTH + 8;
    private static final int ROW_STEP = 24;
    private final int bossId;
    private int page;
    private int titleY;

    public XenoDebuggerScreen(int bossId)
    {
        super(Text.literal("Xeno Debugger"));
        this.bossId = bossId;
    }

    @Override
    protected void init()
    {
        int center = width / 2;
        int buttonWidth = Math.min(BUTTON_WIDTH, (width - 16) / 2);
        if (bossId == XenoDebugPacket.NO_BOSS)
        {
            titleY = height / 2 - ROW_STEP;
            button(center - buttonWidth / 2, height / 2, buttonWidth, Text.literal("Spawn Boss"), XenoDebugPacket.Operation.SPAWN, null);
            return;
        }
        int columns = width >= 2 * COLUMN_STEP ? 2 : 1;
        int rows = Math.max(1, (height - 4 * ROW_STEP) / ROW_STEP);
        int capacity = rows * columns;
        int pages = Math.max(1, (MOVES.length + capacity - 1) / capacity);
        page = MathHelper.clamp(page, 0, pages - 1);
        rows = Math.min(rows, (MOVES.length + columns - 1) / columns);
        titleY = (height - (rows + (pages > 1 ? 4 : 3)) * ROW_STEP) / 2 + 4;
        int top = titleY + ROW_STEP - 4;
        button(center - buttonWidth - 4, top, buttonWidth, Text.literal("Clear Target"), XenoDebugPacket.Operation.CLEAR, null);
        button(center + 4, top, buttonWidth, Text.literal("Normal State"), XenoDebugPacket.Operation.NORMAL, null);
        int left = center - (columns == 2 ? COLUMN_STEP : buttonWidth / 2);
        for (int i = 0; i < capacity && page * capacity + i < MOVES.length; i++)
        {
            XenoDebugMove move = MOVES[page * capacity + i];
            button(left + i % columns * COLUMN_STEP, top + (1 + i / columns) * ROW_STEP, buttonWidth, Text.literal(move.name()), XenoDebugPacket.Operation.LOOP, move);
        }
        int bottom = top + (rows + 1) * ROW_STEP;
        if (pages > 1)
        {
            addDrawableChild(ButtonWidget.builder(Text.literal("<"), button -> changePage(-1)).dimensions(center - 64, bottom, 60, 20).build()).active = page > 0;
            addDrawableChild(ButtonWidget.builder(Text.literal(">"), button -> changePage(1)).dimensions(center + 4, bottom, 60, 20).build()).active = page + 1 < pages;
            bottom += ROW_STEP;
        }
        button(center - buttonWidth / 2, bottom, buttonWidth, Text.literal("Remove Boss"), XenoDebugPacket.Operation.REMOVE, null);
    }

    private void changePage(int delta)
    {
        page += delta;
        clearChildren();
        init();
    }

    private void button(int x, int y, int size, Text label, XenoDebugPacket.Operation operation, @Nullable XenoDebugMove move)
    {
        ButtonWidget.PressAction press = button ->
        {
            AllPackets.toServer(new XenoDebugPacket(operation, bossId, move));
            close();
        };
        Text shortName = textRenderer.getWidth(label) <= size - 8 ? label : Text.literal(textRenderer.trimToWidth(label.getString(), size - 16) + "…");
        ButtonWidget widget = addDrawableChild(ButtonWidget.builder(shortName, press).dimensions(x, y, size, 20).build());
        if (move != null)
        {
            widget.setTooltip(Tooltip.of(label));
        }
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta)
    {
        renderBackground(context);
        context.drawCenteredTextWithShadow(textRenderer, title, width / 2, titleY, 0xFFFFFF);
        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean shouldPause()
    {
        return false;
    }
}

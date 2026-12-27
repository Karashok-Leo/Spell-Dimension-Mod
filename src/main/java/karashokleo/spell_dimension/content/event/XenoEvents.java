package karashokleo.spell_dimension.content.event;

import karashokleo.spell_dimension.content.entity.xeno.XenoEntity;
import karashokleo.spell_dimension.init.AllItems;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;

public final class XenoEvents
{
    public static void init()
    {
        AllItems.XENO_DEBUGGER.registerInteractions();
        ServerEntityEvents.ENTITY_UNLOAD.register(
            (entity, world) ->
            {
                if (entity instanceof XenoEntity boss)
                {
                    boss.clearEncounter();
                }
            }
        );
    }
}

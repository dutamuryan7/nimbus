package com.nimbusmod.client.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Lightning's sky flash (0 when not flashing, or when the player turned flashes off in Accessibility). */
@Mixin(ClientLevel.class)
public interface ClientLevelAccessor {
	@Invoker("getSkyFlashTime")
	int nimbus$skyFlashTime();
}

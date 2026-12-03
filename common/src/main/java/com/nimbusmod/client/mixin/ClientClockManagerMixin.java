package com.nimbusmod.client.mixin;

import com.nimbusmod.client.NimbusPreview;
import net.minecraft.client.ClientClockManager;
import net.minecraft.core.Holder;
import net.minecraft.world.clock.WorldClock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Preview: sky, sun and cloud colour follow the Preview time (client only). */
@Mixin(ClientClockManager.class)
public class ClientClockManagerMixin {
	@Inject(method = "getTotalTicks", at = @At("RETURN"), cancellable = true)
	private void nimbus$previewTime(Holder<WorldClock> definition, CallbackInfoReturnable<Long> cir) {
		if (NimbusPreview.active) {
			cir.setReturnValue(NimbusPreview.fakeTicks(cir.getReturnValue()));
		}
	}

	// getPartialTick is NeoForge-only (vanilla clocks have no partial tick): optional so Fabric skips it.
	@Inject(method = "getPartialTick", at = @At("HEAD"), cancellable = true, require = 0)
	private void nimbus$previewPartial(Holder<WorldClock> definition, CallbackInfoReturnable<Float> cir) {
		if (NimbusPreview.active) {
			cir.setReturnValue(0f);
		}
	}
}

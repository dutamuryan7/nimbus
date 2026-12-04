package com.nimbusmod.client.compat;

/**
 * Distant Horizons' render event listener, kept out of NimbusDhDepth: an anonymous DH event class makes the JVM
 * load DH types while verifying the class that holds it, which crashed Nimbus when DH isn't installed.
 */
final class NimbusDhEvents {
	private NimbusDhEvents() {
	}

	static void bind() {
		com.seibel.distanthorizons.api.DhApi.events.bind(com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeRenderEvent.class,
				new com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeRenderEvent() {
					@Override
					public void beforeRender(
							com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiCancelableEventParam<com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiRenderParam> event) {
						var param = event.value;
						NimbusDhDepth.nativeDhProjection = com.seibel.distanthorizons.core.util.math.DhMat4f.createJomlMatrix(param.dhProjectionMatrix);
						NimbusDhDepth.nativeMcProjection = com.seibel.distanthorizons.core.util.math.DhMat4f.createJomlMatrix(param.mcProjectionMatrix);
						NimbusDhDepth.nativeNear = param.nearClipPlane;
						NimbusDhDepth.nativeFar = param.farClipPlane;
						NimbusDhDepth.nativeFrame = NimbusDhDepth.frame;
					}
				});
	}
}

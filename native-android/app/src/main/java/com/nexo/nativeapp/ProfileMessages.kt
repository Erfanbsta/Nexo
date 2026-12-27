package com.nexo.nativeapp

import com.nexo.nativeapp.nativeengine.NativeProfileConfigValidationUseCase
import com.nexo.nativeapp.nativeengine.toSafeUiMessage

/** User-facing result of testing a saved config with the Xray engine. */
internal fun NativeProfileConfigValidationUseCase.Outcome.toUserMessage(): String = when (this) {
    NativeProfileConfigValidationUseCase.Outcome.ConfigAcceptedByEngine ->
        "Xray accepted this profile configuration. No VPN connection was started."
    is NativeProfileConfigValidationUseCase.Outcome.ProfileResolutionFailed -> failure.toSafeUiMessage()
    NativeProfileConfigValidationUseCase.Outcome.UnsupportedProfileProtocol ->
        "This profile protocol is not supported by the Xray-only engine."
    NativeProfileConfigValidationUseCase.Outcome.InvalidConfig ->
        "The profile configuration is empty or invalid."
    NativeProfileConfigValidationUseCase.Outcome.UnsupportedFeature ->
        "This config uses an Xray feature or field combination that Native Nexo does not support yet."
    NativeProfileConfigValidationUseCase.Outcome.SessionAssemblyFailed ->
        "Native could not prepare the Xray TUN session configuration for this profile."
    NativeProfileConfigValidationUseCase.Outcome.ConfigTooLarge ->
        "The profile configuration exceeds the size limit."
    NativeProfileConfigValidationUseCase.Outcome.RuntimeUnavailable ->
        "The packaged Xray runtime is unavailable."
    NativeProfileConfigValidationUseCase.Outcome.AssetsUnavailable ->
        "Required private Xray geodata assets could not be prepared."
    NativeProfileConfigValidationUseCase.Outcome.ValidationStorageFailure ->
        "Private validation storage failed or could not be cleaned."
    NativeProfileConfigValidationUseCase.Outcome.EngineTestTimedOut ->
        "Xray configuration validation timed out."
    NativeProfileConfigValidationUseCase.Outcome.EngineRejectedConfig ->
        "Xray rejected this profile configuration."
}

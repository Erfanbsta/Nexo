package com.nexo.nativeapp

/**
 * An Activity configuration change transfers its retained VPN session to the
 * replacement Activity. Only a real Activity finish should dispose that session.
 */
internal fun shouldCloseNativeVpnSessionOnDestroy(isChangingConfigurations: Boolean): Boolean =
    !isChangingConfigurations

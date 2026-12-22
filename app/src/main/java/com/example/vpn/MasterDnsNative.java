package com.example.vpn;

/**
 * JNI entry points for the pinned MasterDnsVPN Go client.
 * The matching native bridge is built from the pinned upstream module and
 * packaged as libmasterdns_bridge.so for each supported Android ABI.
 */
public final class MasterDnsNative {
    static {
        System.loadLibrary("masterdns_bridge");
    }

    private MasterDnsNative() {
    }

    public static native boolean start(
            String configPath,
            String resolversPath,
            String logPath
    );

    public static native boolean stop();

    public static native boolean isRunning();

    public static native String lastError();
}

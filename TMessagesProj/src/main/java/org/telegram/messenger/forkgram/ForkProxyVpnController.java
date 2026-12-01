package org.telegram.messenger.forkgram;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;

import org.telegram.tgnet.ConnectionsManager;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.SharedConfig;
import org.telegram.utils.proxy.ProxySettings;

// Tele iOS: automatically disable the active proxy while a VPN is active and
// restore it when the VPN goes away (b78 fork feature).
public final class ForkProxyVpnController extends ConnectivityManager.NetworkCallback {
    private static final String PREF_KEY = "forkProxyDisableOnVpn";
    private static volatile boolean registered;
    private static volatile boolean suppressActive;

    private ForkProxyVpnController() {
    }

    private static void applyProxy(boolean enable) {
        SharedConfig.ProxyInfo proxyInfo = SharedConfig.currentProxy;
        ProxySettings settings = proxyInfo != null ? proxyInfo.settings : null;
        ConnectionsManager.setProxySettings(enable, settings);
        NotificationCenter.getGlobalInstance().postNotificationName(NotificationCenter.proxySettingsChanged);
    }

    public static void evaluate() {
        if (isVpnConnected()) {
            if (isEnabled() && !suppressActive && SharedConfig.isProxyEnabled()) {
                suppressActive = true;
                applyProxy(false);
            }
            return;
        }
        if (suppressActive) {
            suppressActive = false;
            if (MessagesController.getGlobalMainSettings().getBoolean("proxy_enabled", false) && SharedConfig.currentProxy != null) {
                applyProxy(true);
            }
        }
    }

    private static ConnectivityManager getConnectivityManager() {
        Context context = ApplicationLoader.applicationContext;
        if (context == null) {
            return null;
        }
        return (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
    }

    public static void init() {
        if (registered) {
            return;
        }
        registered = true;
        try {
            ConnectivityManager cm = getConnectivityManager();
            if (cm != null) {
                cm.registerNetworkCallback(
                        new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_VPN).addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build(),
                        new ForkProxyVpnController());
            }
        } catch (Exception e) {
            FileLog.e(e);
        }
        AndroidUtilities.runOnUIThread(ForkProxyVpnController::evaluate);
    }

    public static boolean isEnabled() {
        return MessagesController.getGlobalMainSettings().getBoolean(PREF_KEY, false);
    }

    private static boolean isVpnConnected() {
        try {
            ConnectivityManager cm = getConnectivityManager();
            if (cm != null) {
                Network[] allNetworks = cm.getAllNetworks();
                if (allNetworks != null) {
                    for (Network network : allNetworks) {
                        NetworkCapabilities caps = cm.getNetworkCapabilities(network);
                        if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)) {
                            return true;
                        }
                    }
                }
            }
            return false;
        } catch (Exception e) {
            FileLog.e(e);
            return false;
        }
    }

    public static void setEnabled(boolean value) {
        MessagesController.getGlobalMainSettings().edit().putBoolean(PREF_KEY, value).commit();
        AndroidUtilities.runOnUIThread(ForkProxyVpnController::evaluate);
    }

    @Override
    public void onAvailable(Network network) {
        AndroidUtilities.runOnUIThread(ForkProxyVpnController::evaluate);
    }

    @Override
    public void onLost(Network network) {
        AndroidUtilities.runOnUIThread(ForkProxyVpnController::evaluate);
    }
}

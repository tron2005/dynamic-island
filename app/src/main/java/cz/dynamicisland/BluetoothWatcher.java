package cz.dynamicisland;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothManager;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Handler;
import android.os.ParcelUuid;
import android.os.SystemClock;
import android.util.Log;

import java.util.HashMap;
import java.util.Map;

/**
 * Sleduje připojení zvukových zařízení přes Bluetooth (sluchátka, reproduktor, auto) a jejich baterii.
 * Hodinky, klávesnice, počítače a telefony vynechává, aby ostrůvek nerušil.
 * Vše potřebuje povolení BLUETOOTH_CONNECT; bez něj systém události vůbec nepošle.
 */
final class BluetoothWatcher {

    interface Listener {
        void onConnected(Info d);

        void onDisconnected(Info d);

        /** @param low baterie právě klesla pod 20 nebo 10 % */
        void onBattery(Info d, int level, boolean low);
    }

    static final class Info {
        final String address, name;
        final int icon;
        int battery = -1;

        Info(String address, String name, int icon) {
            this.address = address;
            this.name = name;
            this.icon = icon;
        }
    }

    private static final String TAG = "IslandBt";
    // Systém je posílá odjakživa, jen nejsou ve veřejném SDK jako konstanty.
    private static final String ACTION_BATTERY = "android.bluetooth.device.action.BATTERY_LEVEL_CHANGED";
    private static final String EXTRA_BATTERY = "android.bluetooth.device.extra.BATTERY_LEVEL";
    /** Krátké výpadky spojení (sluchátka v uchu přepínají) se jako odpojení neohlašují. */
    private static final long DISCONNECT_SETTLE = 3000;

    // Profily, podle kterých poznáme zvukové zařízení, když nehlásí svou třídu.
    private static final ParcelUuid[] AUDIO_UUIDS = {
            ParcelUuid.fromString("0000110B-0000-1000-8000-00805F9B34FB"),   // A2DP – přehrávání
            ParcelUuid.fromString("0000111E-0000-1000-8000-00805F9B34FB"),   // handsfree
            ParcelUuid.fromString("00001108-0000-1000-8000-00805F9B34FB"),   // headset
            ParcelUuid.fromString("0000184E-0000-1000-8000-00805F9B34FB"),   // LE Audio
    };

    private final Context ctx;
    private final Handler handler;
    private final Listener listener;
    private final Map<String, Info> connected = new HashMap<>();
    private final Map<String, Runnable> pendingDisconnect = new HashMap<>();
    /** Baterie zařízení, která se ještě neohlásila jako připojená (přijde-li baterie dřív). */
    private final Map<String, Integer> earlyBattery = new HashMap<>();
    private String lastName;
    private long lastNameAt;
    private boolean registered;

    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent intent) {
            BluetoothDevice dev = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice.class);
            String action = intent.getAction();
            if (dev == null || action == null) return;
            try {
                switch (action) {
                    case BluetoothDevice.ACTION_ACL_CONNECTED:
                        onConnected(dev);
                        break;
                    case BluetoothDevice.ACTION_ACL_DISCONNECTED:
                        onDisconnected(dev);
                        break;
                    case ACTION_BATTERY:
                        onBattery(dev, intent.getIntExtra(EXTRA_BATTERY, -1));
                        break;
                    default:
                        break;
                }
            } catch (SecurityException e) {
                Log.w(TAG, "Chybí povolení Bluetooth", e);
            }
        }
    };

    BluetoothWatcher(Context ctx, Handler handler, Listener listener) {
        this.ctx = ctx;
        this.handler = handler;
        this.listener = listener;
    }

    void start() {
        IntentFilter f = new IntentFilter();
        f.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
        f.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
        f.addAction(ACTION_BATTERY);
        // Chráněné systémové vysílání posílá Bluetooth (jiný proces než systém), proto EXPORTED;
        // jiná aplikace tyto akce poslat nemůže.
        ctx.registerReceiver(receiver, f, null, handler, Context.RECEIVER_EXPORTED);
        registered = true;
        seedConnected();
    }

    /**
     * Zapamatuje si sluchátka připojená už před spuštěním ostrůvku (třeba po aktualizaci aplikace),
     * aby fungovalo jejich odpojení a upozornění na slabou baterii. Nic neohlašuje.
     */
    void seedConnected() {
        if (!Permissions.bluetooth(ctx)) return;
        BluetoothManager bm = ctx.getSystemService(BluetoothManager.class);
        BluetoothAdapter adapter = bm != null ? bm.getAdapter() : null;
        if (adapter == null) return;
        BluetoothProfile.ServiceListener l = new BluetoothProfile.ServiceListener() {
            @Override
            public void onServiceConnected(int profile, BluetoothProfile proxy) {
                try {
                    for (BluetoothDevice d : proxy.getConnectedDevices()) {
                        if (connected.containsKey(d.getAddress())) continue;
                        Info info = describe(d);
                        if (info != null) connected.put(info.address, info);
                    }
                } catch (SecurityException e) {
                    Log.w(TAG, "Chybí povolení Bluetooth", e);
                } finally {
                    adapter.closeProfileProxy(profile, proxy);
                }
            }

            @Override
            public void onServiceDisconnected(int profile) {
            }
        };
        try {
            adapter.getProfileProxy(ctx, l, BluetoothProfile.A2DP);
            adapter.getProfileProxy(ctx, l, BluetoothProfile.HEADSET);
        } catch (RuntimeException e) {
            Log.w(TAG, "Nelze zjistit připojená zařízení", e);
        }
    }

    void stop() {
        if (registered) {
            try {
                ctx.unregisterReceiver(receiver);
            } catch (RuntimeException ignored) {
            }
            registered = false;
        }
        for (Runnable r : pendingDisconnect.values()) handler.removeCallbacks(r);
        pendingDisconnect.clear();
        connected.clear();
        earlyBattery.clear();
    }

    private void onConnected(BluetoothDevice dev) {
        String addr = dev.getAddress();
        Runnable pending = pendingDisconnect.remove(addr);
        if (pending != null) {
            handler.removeCallbacks(pending);   // jen krátký výpadek – nic neohlašovat
            return;
        }
        if (connected.containsKey(addr)) return;
        Info info = describe(dev);
        if (info == null) return;
        Integer early = earlyBattery.remove(addr);
        if (early != null) info.battery = early;
        connected.put(addr, info);
        // Zařízení s Bluetooth i LE se může připojit dvakrát pod jinou adresou – ohlásíme jednou.
        long now = SystemClock.elapsedRealtime();
        if (info.name.equals(lastName) && now - lastNameAt < 5000) return;
        lastName = info.name;
        lastNameAt = now;
        listener.onConnected(info);
    }

    private void onDisconnected(BluetoothDevice dev) {
        String addr = dev.getAddress();
        Info info = connected.get(addr);
        if (info == null || pendingDisconnect.containsKey(addr)) return;
        Runnable r = () -> {
            pendingDisconnect.remove(addr);
            connected.remove(addr);
            listener.onDisconnected(info);
        };
        pendingDisconnect.put(addr, r);
        handler.postDelayed(r, DISCONNECT_SETTLE);
    }

    private void onBattery(BluetoothDevice dev, int level) {
        if (level < 0 || level > 100) return;
        Info info = connected.get(dev.getAddress());
        if (info == null) {
            // Baterie dorazila dřív než ohlášení připojení – použije se, až se zařízení připojí.
            earlyBattery.put(dev.getAddress(), level);
            return;
        }
        int prev = info.battery;
        info.battery = level;
        boolean low = prev >= 0 && ((prev > 20 && level <= 20) || (prev > 10 && level <= 10));
        listener.onBattery(info, level, low);
    }

    /**
     * Zvukové zařízení s ikonou podle druhu, nebo null pro vše ostatní.
     * Volá se jen s povolením Bluetooth (bez něj události nechodí); případnou SecurityException chytá volající.
     */
    @SuppressLint("MissingPermission")
    private static Info describe(BluetoothDevice dev) {
        BluetoothClass cls = dev.getBluetoothClass();
        int major = cls != null ? cls.getMajorDeviceClass() : BluetoothClass.Device.Major.UNCATEGORIZED;
        int icon;
        if (major == BluetoothClass.Device.Major.AUDIO_VIDEO) {
            switch (cls.getDeviceClass()) {
                case BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO:
                    icon = R.drawable.ic_car;
                    break;
                case BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER:
                case BluetoothClass.Device.AUDIO_VIDEO_PORTABLE_AUDIO:
                case BluetoothClass.Device.AUDIO_VIDEO_HIFI_AUDIO:
                    icon = R.drawable.ic_speaker;
                    break;
                case BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES:
                case BluetoothClass.Device.AUDIO_VIDEO_WEARABLE_HEADSET:
                    icon = R.drawable.ic_headphones;
                    break;
                default:
                    icon = R.drawable.ic_bluetooth;
                    break;
            }
        } else if (major == BluetoothClass.Device.Major.UNCATEGORIZED && hasAudioProfile(dev)) {
            icon = R.drawable.ic_headphones;
        } else {
            return null;
        }
        String name = dev.getAlias();
        if (name == null || name.isEmpty()) name = dev.getName();
        if (name == null || name.isEmpty()) name = "Bluetooth";
        return new Info(dev.getAddress(), name, icon);
    }

    @SuppressLint("MissingPermission")
    private static boolean hasAudioProfile(BluetoothDevice dev) {
        ParcelUuid[] uuids = dev.getUuids();
        if (uuids == null) return false;
        for (ParcelUuid u : uuids) {
            for (ParcelUuid a : AUDIO_UUIDS) if (a.equals(u)) return true;
        }
        return false;
    }
}

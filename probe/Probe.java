import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.os.Looper;
import android.os.Process;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Answers one question on a real phone: can the shell user give each app its own output and volume?
 * Run with app_process, which has the same identity as a Shizuku service. Everything is undone on exit.
 *
 *   Probe info
 *   Probe route  <seconds> <package>=speaker|bt ...
 *   Probe output <seconds> speaker|bt      (all media, whole phone)
 *   Probe volume <seconds> <package>=<0-100> ...
 */
public class Probe {
    static final int RULE_MATCH_UID = 4;
    static final int ROUTE_FLAG_RENDER = 1;
    static final String POLICY = "android.media.audiopolicy.";

    public static void main(String[] args) throws Exception {
        Looper.prepareMainLooper();
        String cmd = args.length == 0 ? "info" : args[0];
        System.out.println("uid=" + Process.myUid() + " sdk=" + android.os.Build.VERSION.SDK_INT + " model=" + android.os.Build.MODEL);
        switch (cmd) {
            case "info": info(); break;
            case "route": route(Integer.parseInt(args[1]), targets(args)); break;
            case "output": output(Integer.parseInt(args[1]), output(args[2])); break;
            case "volume": volume(Integer.parseInt(args[1]), targets(args)); break;
            default: throw new IllegalArgumentException("unknown command " + cmd);
        }
        System.exit(0);
    }

    static Map<String, String> targets(String[] args) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 2; i < args.length; i++) {
            String[] kv = args[i].split("=", 2);
            m.put(kv[0], kv[1]);
        }
        if (m.isEmpty()) throw new IllegalArgumentException("give at least one package=value");
        return m;
    }

    static void info() throws Exception {
        for (AudioDeviceInfo d : outputs()) System.out.println("output " + kind(d.getType()) + " \"" + d.getProductName() + "\"");
        printPlaying(packages());
    }

    static void route(int seconds, Map<String, String> targets) throws Exception {
        Map<Integer, String> names = packages();
        Map<AudioDeviceInfo, List<Integer>> byDevice = new LinkedHashMap<>();
        for (Map.Entry<String, String> t : targets.entrySet()) {
            byDevice.computeIfAbsent(output(t.getValue()), d -> new ArrayList<>()).add(uid(names, t.getKey()));
        }
        // Android binds every rule to the first open output that supports the device, so rules for two devices share one
        // output and both apps follow the first rule. Seen on a Xiaomi 17T. Leave apps on the default device without a rule.
        if (byDevice.size() > 1) throw new IllegalArgumentException("route to one output only; other apps keep the default");
        System.out.println("before:");
        printPlaying(names);

        Object builder = Class.forName(POLICY + "AudioPolicy$Builder").getConstructor(android.content.Context.class).newInstance((Object) null);
        for (Map.Entry<AudioDeviceInfo, List<Integer>> e : byDevice.entrySet()) {
            builder.getClass().getMethod("addMix", Class.forName(POLICY + "AudioMix")).invoke(builder, mix(e.getKey(), e.getValue()));
        }
        Object policy = builder.getClass().getMethod("build").invoke(builder);
        Method register = AudioManager.class.getDeclaredMethod("registerAudioPolicyStatic", policy.getClass());
        register.setAccessible(true);
        Object result = register.invoke(null, policy);
        System.out.println("registerAudioPolicy=" + result + " (0 is success)");
        if (!Integer.valueOf(0).equals(result)) return;
        try {
            watch(seconds, names);
        } finally {
            Method unregister = AudioManager.class.getDeclaredMethod("unregisterAudioPolicyAsyncStatic", policy.getClass());
            unregister.setAccessible(true);
            unregister.invoke(null, policy);
        }
        Thread.sleep(1500);
        System.out.println("after:");
        printPlaying(names);
    }

    static Object mix(AudioDeviceInfo device, List<Integer> uids) throws Exception {
        Class<?> ruleType = Class.forName(POLICY + "AudioMixingRule");
        Object rule = Class.forName(POLICY + "AudioMixingRule$Builder").getConstructor().newInstance();
        for (int uid : uids) rule.getClass().getMethod("addMixRule", int.class, Object.class).invoke(rule, RULE_MATCH_UID, uid);
        Object mix = Class.forName(POLICY + "AudioMix$Builder").getConstructor(ruleType).newInstance(rule.getClass().getMethod("build").invoke(rule));
        AudioFormat format = new AudioFormat.Builder().setSampleRate(48000).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build();
        mix.getClass().getMethod("setFormat", AudioFormat.class).invoke(mix, format);
        mix.getClass().getMethod("setRouteFlags", int.class).invoke(mix, ROUTE_FLAG_RENDER);
        mix.getClass().getMethod("setDevice", AudioDeviceInfo.class).invoke(mix, device);
        return mix.getClass().getMethod("build").invoke(mix);
    }

    static void output(int seconds, AudioDeviceInfo device) throws Exception {
        Map<Integer, String> names = packages();
        Object service = service();
        int strategy = mediaStrategy(service);
        Object target = Class.forName("android.media.AudioDeviceAttributes").getConstructor(AudioDeviceInfo.class).newInstance(device);
        Method remove = service.getClass().getMethod("removePreferredDevicesForStrategy", int.class);
        // Android keeps this preference after the caller dies, so undo it even when the probe is killed.
        Thread undo = new Thread(() -> {
            try { System.out.println("removed=" + remove.invoke(service, strategy)); } catch (Exception e) { e.printStackTrace(); }
        });
        Runtime.getRuntime().addShutdownHook(undo);
        Object result = service.getClass().getMethod("setPreferredDevicesForStrategy", int.class, List.class).invoke(service, strategy, List.of(target));
        System.out.println("setPreferredDevicesForStrategy=" + result + " (0 is success)");
        watch(seconds, names);
    }

    static int mediaStrategy(Object service) throws Exception {
        AudioAttributes media = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build();
        for (Object s : (List<?>) service.getClass().getMethod("getAudioProductStrategies").invoke(service)) {
            if ((Boolean) s.getClass().getMethod("supportsAudioAttributes", AudioAttributes.class).invoke(s, media)) return (Integer) s.getClass().getMethod("getId").invoke(s);
        }
        throw new IllegalStateException("no media strategy");
    }

    static void volume(int seconds, Map<String, String> targets) throws Exception {
        Map<Integer, String> names = packages();
        Map<Integer, Float> wanted = new LinkedHashMap<>();
        for (Map.Entry<String, String> t : targets.entrySet()) {
            float v = Integer.parseInt(t.getValue()) / 100f;
            if (v < 0 || v > 1) throw new IllegalArgumentException("volume must be 0-100");
            wanted.put(uid(names, t.getKey()), v);
        }
        try {
            for (int i = 0; i < seconds; i++) {
                int players = setVolumes(wanted, false);
                if (i == 0) System.out.println("volume set on " + players + " player(s)");
                Thread.sleep(1000);
            }
        } finally {
            System.out.println("restored " + setVolumes(wanted, true) + " player(s) to 100%");
        }
    }

    static int setVolumes(Map<Integer, Float> wanted, boolean restore) throws Exception {
        int players = 0;
        for (AudioPlaybackConfiguration c : playing()) {
            Float v = wanted.get(clientUid(c));
            if (v == null) continue;
            Object proxy = c.getClass().getMethod("getPlayerProxy").invoke(c);
            proxy.getClass().getMethod("setVolume", float.class).invoke(proxy, restore ? 1f : v);
            players++;
        }
        return players;
    }

    static void watch(int seconds, Map<Integer, String> names) throws Exception {
        for (int i = 0; i < seconds; i += 3) {
            Thread.sleep(3000);
            System.out.println("t=" + (i + 3) + "s:");
            printPlaying(names);
        }
    }

    static void printPlaying(Map<Integer, String> names) throws Exception {
        for (AudioPlaybackConfiguration c : playing()) {
            int uid = clientUid(c);
            boolean active = (Boolean) c.getClass().getMethod("isActive").invoke(c);
            AudioDeviceInfo d = c.getAudioDeviceInfo();
            if (active) System.out.println("  playing " + names.getOrDefault(uid, "uid " + uid) + " on " + (d == null ? "unknown" : kind(d.getType())));
        }
    }

    @SuppressWarnings("unchecked")
    static List<AudioPlaybackConfiguration> playing() throws Exception {
        Object service = service();
        return (List<AudioPlaybackConfiguration>) service.getClass().getMethod("getActivePlaybackConfigurations").invoke(service);
    }

    static Object service() throws Exception {
        Method getService = AudioManager.class.getDeclaredMethod("getService");
        getService.setAccessible(true);
        return getService.invoke(null);
    }

    static int clientUid(AudioPlaybackConfiguration c) throws Exception {
        return (Integer) c.getClass().getMethod("getClientUid").invoke(c);
    }

    static AudioDeviceInfo[] outputs() throws Exception {
        return (AudioDeviceInfo[]) AudioManager.class.getMethod("getDevicesStatic", int.class).invoke(null, AudioManager.GET_DEVICES_OUTPUTS);
    }

    static AudioDeviceInfo output(String want) throws Exception {
        for (AudioDeviceInfo d : outputs()) if (kind(d.getType()).equals(want)) return d;
        throw new IllegalStateException("no \"" + want + "\" output is connected");
    }

    static String kind(int type) {
        switch (type) {
            case AudioDeviceInfo.TYPE_BUILTIN_SPEAKER: return "speaker";
            case AudioDeviceInfo.TYPE_BLUETOOTH_A2DP:
            case AudioDeviceInfo.TYPE_BLE_HEADSET:
            case AudioDeviceInfo.TYPE_BLE_SPEAKER: return "bt";
            default: return "type" + type;
        }
    }

    static int uid(Map<Integer, String> names, String pkg) {
        for (Map.Entry<Integer, String> e : names.entrySet()) if (List.of(e.getValue().split(",")).contains(pkg)) return e.getKey();
        throw new IllegalArgumentException(pkg + " is not installed");
    }

    /** uid to package names of the main user; packages that share a uid are joined with commas. */
    static Map<Integer, String> packages() throws Exception {
        Map<Integer, String> names = new LinkedHashMap<>();
        java.lang.Process p = new ProcessBuilder("cmd", "package", "list", "packages", "-U", "--user", "0").start();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
            for (String line; (line = r.readLine()) != null; ) {
                String[] parts = line.split(" uid:");
                if (parts.length == 2) names.merge(Integer.parseInt(parts[1].split(",")[0].trim()), parts[0].replace("package:", ""), (a, b) -> a + "," + b);
            }
        }
        return names;
    }
}

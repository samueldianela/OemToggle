package com.example.oemtoggle;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.text.method.ScrollingMovementMethod;
import android.widget.EditText;
import android.widget.Switch;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

public class MainActivity extends Activity {

    private static final String PROP = "ro.boot.other.locked";
    private static final String PREFS = "state";
    private static final String PREF_ORIGINAL = "original_locked";
    private static final String PREF_CUSTOM_RP = "custom_resetprop";
    private static final String MODULE_DIR = "/data/adb/modules/oemtoggle";
    private static final String MGR_DETECT =
            "MGR=unknown; "
                    + "if [ -d /data/adb/magisk ] || [ -x /data/adb/magisk/magisk ]; then MGR=Magisk; fi; "
                    + "KS=; "
                    + "if [ -x /data/adb/ksud ]; then KS=/data/adb/ksud; "
                    + "elif [ -x /data/adb/ksu/bin/ksud ]; then KS=/data/adb/ksu/bin/ksud; fi; "
                    + "if [ -n \"$KS\" ]; then V=$($KS --version 2>/dev/null); "
                    + "case \"$V\" in *Next*|*next*) MGR=KernelSU_Next;; *) MGR=KernelSU;; esac; fi; "
                    + "if [ -x /data/adb/apd ] || [ -d /data/adb/ap ]; then MGR=APatch; fi; ";
    private static final String MODULE_PROP =
            "id=oemtoggle\nname=OEM Toggle\nversion=1.0\nversionCode=1\ndescription=Reapply OEM unlocking property at boot\n";
    private static final String MODULE_SCRIPT =
            "#!/system/bin/sh\n"
                    + "RP=$(command -v resetprop 2>/dev/null)\n"
                    + "[ -n \"$RP\" ] || { for p in /data/adb/magisk/resetprop /data/adb/ksu/resetprop /data/adb/ap/resetprop; do [ -x \"$p\" ] && RP=\"$p\" && break; done; }\n"
                    + "[ -x \"$RP\" ] || exit 0\n"
                    + "\"$RP\" ro.boot.other.locked 0\n";

    private TextView statusText;
    private TextView logText;
    private Switch oemSwitch;
    private Switch persistSwitch;
    private EditText customPath;
    private boolean busy;
    private String original = "1";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        statusText = findViewById(R.id.statusText);
        logText = findViewById(R.id.logText);
        oemSwitch = findViewById(R.id.oemSwitch);
        persistSwitch = findViewById(R.id.persistSwitch);
        customPath = findViewById(R.id.customPath);
        logText.setMovementMethod(new ScrollingMovementMethod());

        String saved = getSharedPreferences(PREFS, MODE_PRIVATE).getString(PREF_ORIGINAL, null);
        if (saved != null) {
            original = saved;
        }
        customPath.setText(getSharedPreferences(PREFS, MODE_PRIVATE).getString(PREF_CUSTOM_RP, ""));

        oemSwitch.setOnCheckedChangeListener((view, checked) -> {
            if (busy) {
                return;
            }
            busy = true;
            view.setChecked(!checked);
            busy = false;
            showConfirm(checked);
        });

        persistSwitch.setOnCheckedChangeListener((view, checked) -> {
            if (busy) {
                return;
            }
            busy = true;
            view.setChecked(!checked);
            busy = false;
            showPersistConfirm(checked);
        });

        findViewById(R.id.savePathButton).setOnClickListener(view -> {
            String path = customPath.getText().toString().trim();
            getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(PREF_CUSTOM_RP, path).apply();
            log(path.isEmpty() ? "resetprop path: auto-detect" : "resetprop path: " + path);
            refresh();
        });
        findViewById(R.id.checkButton).setOnClickListener(view -> refresh());
        findViewById(R.id.clearButton).setOnClickListener(view -> logText.setText(""));

        refresh();
    }

    private void log(String message) {
        String time = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
        logText.append("[" + time + "] " + message + "\n");
    }

    private void setControlsEnabled(boolean enabled) {
        oemSwitch.setEnabled(enabled);
        persistSwitch.setEnabled(enabled);
    }

    private String rpResolve() {
        String custom = getSharedPreferences(PREFS, MODE_PRIVATE).getString(PREF_CUSTOM_RP, "");
        StringBuilder script = new StringBuilder();
        if (custom != null && !custom.trim().isEmpty()) {
            script.append("RP=").append(shellQuote(custom.trim())).append("; ");
        } else {
            script.append("RP=; ");
        }
        script.append("[ -n \"$RP\" ] && [ -x \"$RP\" ] || RP=; ");
        script.append("if [ -z \"$RP\" ]; then RP=$(command -v resetprop 2>/dev/null); fi; ");
        script.append("if [ -z \"$RP\" ]; then for p in /data/adb/magisk/resetprop /data/adb/ksu/resetprop /data/adb/ap/resetprop; do [ -x \"$p\" ] && RP=\"$p\" && break; done; fi; ");
        script.append("if [ -z \"$RP\" ]; then m=$(command -v magisk 2>/dev/null); [ -z \"$m\" ] && m=/data/adb/magisk/magisk; ");
        script.append("if [ -x \"$m\" ]; then d=$($m --path 2>/dev/null); [ -x \"$d/magisk/resetprop\" ] && RP=\"$d/magisk/resetprop\"; fi; fi; ");
        return script.toString();
    }

    private void showConfirm(boolean enable) {
        String title = enable ? "Expose OEM unlocking?" : "Restore original value?";
        String message = enable
                ? "Runs as root:\nresetprop " + PROP + " 0\nthen force-stops Settings.\n\n"
                  + "RAM-only: lost after reboot unless boot persistence is enabled. "
                  + "This does NOT unlock the bootloader; on affected One UI 8.5 builds the toggle may be inactive (issue #800)."
                : "Runs as root:\nresetprop " + PROP + " " + original
                  + "\nthen force-stops Settings and disables boot persistence.";

        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("Apply", (dialog, which) -> apply(enable))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showPersistConfirm(boolean enable) {
        String title = enable ? "Persist across reboot?" : "Disable boot persistence?";
        String message = enable
                ? "Creates " + MODULE_DIR + " with a boot script that re-applies " + PROP + "=0 on every start.\n\n"
                  + "Works with Magisk, KernelSU, KernelSU Next and APatch. Still does not unlock the bootloader."
                : "Disables the boot module and restores " + PROP + "=" + original + " now.";

        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("Apply", (dialog, which) -> setPersistence(enable))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void apply(boolean enable) {
        busy = true;
        setControlsEnabled(false);
        String desired = enable ? "0" : original;

        new Thread(() -> {
            String script = rpResolve()
                    + "[ -n \"$RP\" ] || { echo resetprop unavailable; exit 1; }; "
                    + "\"$RP\" " + PROP + " " + desired
                    + " && am force-stop com.android.settings"
                    + (enable ? "" : " && mkdir -p " + MODULE_DIR + " && touch " + MODULE_DIR + "/disable")
                    + " && getprop " + PROP;
            RootShell.Result result = RootShell.run(script, true);
            String actual = lastNonEmptyLine(result.out);
            boolean ok = result.ok() && desired.equals(actual);

            final int undoCode;
            if (!ok) {
                String undoScript = rpResolve()
                        + "[ -n \"$RP\" ] || exit 1; "
                        + "\"$RP\" " + PROP + " " + original + " && am force-stop com.android.settings";
                undoCode = RootShell.run(undoScript, true).code;
            } else {
                undoCode = 0;
            }

            runOnUiThread(() -> {
                setCheckedSilently(ok && enable);
                busy = false;
                setControlsEnabled(true);
                log(ok ? "Applied " + PROP + "=" + desired : "Failed: " + result.out.trim());
                if (!ok) {
                    log("Attempted restore (exit=" + undoCode + ")");
                }
                refresh();
            });
        }, "apply").start();
    }

    private void setPersistence(boolean enable) {
        busy = true;
        setControlsEnabled(false);

        new Thread(() -> {
            String script;
            if (enable) {
                script = "mkdir -p " + MODULE_DIR + "; "
                        + "printf '%s\\n' " + shellQuote(MODULE_PROP) + " > " + MODULE_DIR + "/module.prop; "
                        + "printf '%s\\n' " + shellQuote(MODULE_SCRIPT) + " > " + MODULE_DIR + "/post-fs-data.sh; "
                        + "cp " + MODULE_DIR + "/post-fs-data.sh " + MODULE_DIR + "/service.sh; "
                        + "chmod 755 " + MODULE_DIR + "/post-fs-data.sh " + MODULE_DIR + "/service.sh; "
                        + "rm -f " + MODULE_DIR + "/disable; "
                        + rpResolve()
                        + "[ -n \"$RP\" ] || { echo resetprop unavailable; exit 1; }; "
                        + "\"$RP\" " + PROP + " 0 && am force-stop com.android.settings && echo ok";
            } else {
                script = "mkdir -p " + MODULE_DIR + "; touch " + MODULE_DIR + "/disable; "
                        + rpResolve()
                        + "[ -n \"$RP\" ] || exit 1; "
                        + "\"$RP\" " + PROP + " " + original + " && am force-stop com.android.settings && echo ok";
            }
            RootShell.Result result = RootShell.run(script, true);
            boolean ok = result.ok();

            runOnUiThread(() -> {
                setCheckedSilently(false);
                busy = false;
                setControlsEnabled(true);
                log(ok ? "Boot persistence " + (enable ? "enabled" : "disabled") : "Failed: " + result.out.trim());
                refresh();
            });
        }, "persist").start();
    }

    private void refresh() {
        busy = true;
        setControlsEnabled(false);

        new Thread(() -> {
            RootShell.Result rootCheck = RootShell.run("id -u", true);
            boolean hasRoot = rootCheck.ok() && "0".equals(rootCheck.out.trim());

            String script = MGR_DETECT + rpResolve()
                    + "if [ -f " + MODULE_DIR + "/disable ]; then MODULE=disabled; "
                    + "elif [ -f " + MODULE_DIR + "/post-fs-data.sh ]; then MODULE=enabled; else MODULE=absent; fi; "
                    + "echo MGR:$MGR; "
                    + "echo RESETPROP:${RP:-missing}; "
                    + "echo MODULE:$MODULE; "
                    + "echo MODEL:$(getprop ro.product.model); "
                    + "echo BUILD:$(getprop ro.build.display.id); "
                    + "echo RELEASE:$(getprop ro.build.version.release); "
                    + "echo BL:$(getprop ro.boot.bootloader); "
                    + "echo LOCKED:$(getprop " + PROP + ")";
            RootShell.Result props = RootShell.run(script, hasRoot);
            if (!props.ok() && !hasRoot) {
                props = RootShell.run(script, false);
            }
            Map<String, String> values = parse(props.out);
            String locked = value(values, "LOCKED", "");

            if (hasRoot && ("0".equals(locked) || "1".equals(locked))
                    && getSharedPreferences(PREFS, MODE_PRIVATE).getString(PREF_ORIGINAL, null) == null) {
                original = locked;
                getSharedPreferences(PREFS, MODE_PRIVATE).edit().putString(PREF_ORIGINAL, original).apply();
            }

            final String current = locked;
            final boolean root = hasRoot;
            runOnUiThread(() -> {
                statusText.setText("Root manager: " + value(values, "MGR", "unknown").replace('_', ' ') + "\n"
                        + "Root: " + (root ? "yes" : "NO - grant root in your root manager") + "\n"
                        + "resetprop: " + value(values, "RESETPROP", "missing") + "\n"
                        + "Boot persistence: " + value(values, "MODULE", "absent") + "\n"
                        + "Model: " + value(values, "MODEL", "?") + "\n"
                        + "Build: " + value(values, "BUILD", "?") + "\n"
                        + "Android: " + value(values, "RELEASE", "?") + "\n"
                        + "Bootloader binary: " + value(values, "BL", "?") + "\n"
                        + PROP + ": " + (current.isEmpty() ? "?" : current));
                setCheckedSilently("0".equals(current));
                setPersistCheckedSilently("enabled".equals(value(values, "MODULE", "absent")));
                busy = false;
                setControlsEnabled(true);
                log("Status refreshed (root=" + root + ")");
            });
        }, "status").start();
    }

    private void setCheckedSilently(boolean checked) {
        busy = true;
        oemSwitch.setChecked(checked);
        busy = false;
    }

    private void setPersistCheckedSilently(boolean checked) {
        busy = true;
        persistSwitch.setChecked(checked);
        busy = false;
    }

    private static String shellQuote(String value) {
        return "'" + value.replace("'", "'\\''") + "'";
    }

    private static Map<String, String> parse(String output) {
        Map<String, String> values = new HashMap<>();
        for (String line : output.split("\\R")) {
            int colon = line.indexOf(':');
            if (colon > 0) {
                values.put(line.substring(0, colon).trim(), line.substring(colon + 1).trim());
            }
        }
        return values;
    }

    private static String value(Map<String, String> values, String key, String fallback) {
        String found = values.get(key);
        return found == null || found.isEmpty() ? fallback : found;
    }

    private static String lastNonEmptyLine(String output) {
        String[] lines = output.split("\\R");
        for (int i = lines.length - 1; i >= 0; i--) {
            if (!lines[i].trim().isEmpty()) {
                return lines[i].trim();
            }
        }
        return "";
    }
}

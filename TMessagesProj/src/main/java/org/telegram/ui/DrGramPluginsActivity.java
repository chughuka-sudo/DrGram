package org.telegram.ui;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.DrGramPluginManager;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;
import java.util.Set;

public class DrGramPluginsActivity extends BaseFragment {

    private LinearLayout content;
    private LinearLayout installedContainer;

    @Override
    protected boolean useSimpleActionBar() {
        return true;
    }

    @Override
    public View createView(Context context) {
        setHasOwnBackground(true);
        simpleActionBar.setBackButtonImage(R.drawable.ic_ab_back);
        simpleActionBar.setTitle(LocaleController.getString(R.string.DrGramPluginsTitle));
        simpleActionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) finishFragment();
            }
        });

        FrameLayout root = new FrameLayout(context);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        ScrollView scroll = new ScrollView(context);
        scroll.setFillViewport(true);
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(12), dp(12), dp(12), dp(24));
        scroll.addView(content, new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(scroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        addInfo(LocaleController.getString(R.string.DrGramPluginsSecurity));
        addInfo("Plugin API inspired by exteraGram — https://github.com/exteraSquad/exteraGram");
        addAction(LocaleController.getString(R.string.DrGramPluginsInstall), LocaleController.getString(R.string.DrGramPluginsInstallInfo), this::promptInstall);
        addAction(LocaleController.getString(R.string.DrGramPluginsAddRepository), LocaleController.getString(R.string.DrGramPluginsRepositoryInfo), this::promptRepository);
        addAction(LocaleController.getString(R.string.DrGramPluginsBrowse), LocaleController.getString(R.string.DrGramPluginsBrowseInfo), this::browseRepositories);
        addAction(LocaleController.getString(R.string.DrGramPluginsReload), LocaleController.getString(R.string.DrGramPluginsReloadInfo), this::reloadPlugins);

        addSection(LocaleController.getString(R.string.DrGramPluginsInstalledHeader));
        installedContainer = new LinearLayout(context);
        installedContainer.setOrientation(LinearLayout.VERTICAL);
        content.addView(installedContainer, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        if (!DrGramPluginManager.initialize(context)) {
            addInfo(LocaleController.getString(R.string.DrGramPluginsRuntimeError));
        } else {
            refreshInstalled();
        }
        return fragmentView = root;
    }

    private int dp(float value) {
        return org.telegram.messenger.AndroidUtilities.dp(value);
    }

    private TextView styledText(String text, int size, int color) {
        TextView view = new TextView(getContext());
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    private void addInfo(String text) {
        TextView view = styledText(text, 13, Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
        view.setPadding(dp(14), dp(12), dp(14), dp(12));
        view.setBackground(new ColorDrawable(Theme.getColor(Theme.key_windowBackgroundWhite)));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(8);
        content.addView(view, params);
    }

    private void addSection(String title) {
        TextView view = styledText(title, 15, Theme.getColor(Theme.key_windowBackgroundWhiteBlueText));
        view.setPadding(dp(4), dp(16), dp(4), dp(8));
        content.addView(view, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private void addAction(String title, String subtitle, Runnable action) {
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(12), dp(16), dp(12));
        card.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector)));
        card.addView(styledText(title, 16, Theme.getColor(Theme.key_windowBackgroundWhiteBlackText)));
        card.addView(styledText(subtitle, 13, Theme.getColor(Theme.key_windowBackgroundWhiteGrayText)));
        card.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(6);
        content.addView(card, params);
    }

    private void refreshInstalled() {
        if (installedContainer == null) return;
        installedContainer.removeAllViews();
        try {
            JSONArray plugins = new JSONArray(DrGramPluginManager.getInstalledPluginsJson(getContext()));
            if (plugins.length() == 0) {
                TextView empty = styledText(LocaleController.getString(R.string.DrGramPluginsEmpty), 14,
                        Theme.getColor(Theme.key_windowBackgroundWhiteGrayText));
                empty.setPadding(dp(14), dp(16), dp(14), dp(16));
                installedContainer.addView(empty);
                return;
            }
            for (int i = 0; i < plugins.length(); i++) {
                JSONObject plugin = plugins.optJSONObject(i);
                if (plugin == null) continue;
                String id = plugin.optString("id");
                String name = plugin.optString("name", id);
                String version = plugin.optString("version", "");
                String author = plugin.optString("author", "Unknown");
                boolean enabled = plugin.optBoolean("enabled", false);
                boolean loaded = plugin.optBoolean("loaded", false);
                String error = plugin.optString("error", "");
                String subtitle = "v" + version + " · " + author + " · " +
                        (enabled ? LocaleController.getString(R.string.DrGramPluginsEnabled) : LocaleController.getString(R.string.DrGramPluginsDisabled));
                if (!error.isEmpty()) subtitle += " · " + error;
                addInstalledRow(name, subtitle, () -> showPluginMenu(id, name, enabled));
            }
        } catch (Exception error) {
            FileLog.e(error);
            installedContainer.addView(styledText(error.getMessage(), 13, Color.RED));
        }
    }

    private void addInstalledRow(String title, String subtitle, Runnable click) {
        LinearLayout row = new LinearLayout(getContext());
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(14), dp(12), dp(14), dp(12));
        row.setBackground(Theme.createSelectorDrawable(Theme.getColor(Theme.key_listSelector)));
        row.addView(styledText(title, 16, Theme.getColor(Theme.key_windowBackgroundWhiteBlackText)));
        row.addView(styledText(subtitle, 12, Theme.getColor(Theme.key_windowBackgroundWhiteGrayText)));
        row.setOnClickListener(v -> click.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(4);
        installedContainer.addView(row, params);
    }

    private void showPluginMenu(String pluginId, String name, boolean enabled) {
        CharSequence[] actions = {
                enabled ? LocaleController.getString(R.string.DrGramPluginsDisable) : LocaleController.getString(R.string.DrGramPluginsEnable),
                LocaleController.getString(R.string.DrGramPluginsSettings),
                LocaleController.getString(R.string.DrGramPluginsUninstall)
        };
        new AlertDialog.Builder(getParentActivity())
                .setTitle(name)
                .setItems(actions, (dialog, which) -> {
                    if (which == 0) {
                        boolean success = DrGramPluginManager.setPluginEnabled(getContext(), pluginId, !enabled);
                        Toast.makeText(getContext(), success ? LocaleController.getString(R.string.DrGramPluginsSaved) :
                                LocaleController.getString(R.string.DrGramPluginsActionFailed), Toast.LENGTH_SHORT).show();
                        refreshInstalled();
                    } else if (which == 1) {
                        showPluginSettings(pluginId, name);
                    } else if (which == 2) {
                        new AlertDialog.Builder(getParentActivity())
                                .setTitle(LocaleController.getString(R.string.DrGramPluginsUninstall))
                                .setMessage(LocaleController.getString(R.string.DrGramPluginsUninstallInfo))
                                .setPositiveButton(LocaleController.getString(R.string.DrGramPluginsUninstall), (d, w) -> {
                                    boolean success = DrGramPluginManager.uninstallPlugin(getContext(), pluginId);
                                    Toast.makeText(getContext(), success ? LocaleController.getString(R.string.DrGramPluginsRemoved) :
                                            LocaleController.getString(R.string.DrGramPluginsActionFailed), Toast.LENGTH_SHORT).show();
                                    refreshInstalled();
                                })
                                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                                .show();
                    }
                })
                .show();
    }

    private void showPluginSettings(String pluginId, String pluginName) {
        try {
            JSONArray settings = new JSONArray(DrGramPluginManager.getPluginSettingsJson(getContext(), pluginId));
            ArrayList<JSONObject> controls = new ArrayList<>();
            ArrayList<String> labels = new ArrayList<>();
            for (int i = 0; i < settings.length(); i++) {
                JSONObject item = settings.optJSONObject(i);
                if (item == null) continue;
                String type = item.optString("type");
                if ("header".equals(type)) {
                    labels.add("— " + item.optString("text") + " —");
                    controls.add(item);
                } else if ("switch".equals(type)) {
                    labels.add((item.optBoolean("value") ? "✓ " : "○ ") + item.optString("text"));
                    controls.add(item);
                } else if ("selector".equals(type)) {
                    JSONArray options = item.optJSONArray("items");
                    int selected = item.optInt("value", item.optInt("default", 0));
                    String value = options != null && selected >= 0 && selected < options.length() ? options.optString(selected) : "";
                    labels.add(item.optString("text") + ": " + value);
                    controls.add(item);
                } else if ("text".equals(type)) {
                    labels.add(item.optString("text"));
                    controls.add(item);
                }
            }
            if (controls.isEmpty()) {
                Toast.makeText(getContext(), LocaleController.getString(R.string.DrGramPluginsNoSettings), Toast.LENGTH_SHORT).show();
                return;
            }
            new AlertDialog.Builder(getParentActivity())
                    .setTitle(pluginName)
                    .setItems(labels.toArray(new CharSequence[0]), (dialog, which) -> {
                        JSONObject item = controls.get(which);
                        String type = item.optString("type");
                        String key = item.optString("key");
                        if ("switch".equals(type)) {
                            DrGramPluginManager.setPluginSetting(getContext(), pluginId, key, !item.optBoolean("value", false));
                            showPluginSettings(pluginId, pluginName);
                        } else if ("selector".equals(type)) {
                            JSONArray options = item.optJSONArray("items");
                            if (options == null) return;
                            CharSequence[] values = new CharSequence[options.length()];
                            for (int i = 0; i < options.length(); i++) values[i] = options.optString(i);
                            new AlertDialog.Builder(getParentActivity())
                                    .setTitle(item.optString("text"))
                                    .setItems(values, (d, selected) -> {
                                        DrGramPluginManager.setPluginSetting(getContext(), pluginId, key, selected);
                                        showPluginSettings(pluginId, pluginName);
                                    })
                                    .show();
                        }
                    })
                    .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                    .show();
        } catch (Exception error) {
            FileLog.e(error);
            Toast.makeText(getContext(), LocaleController.getString(R.string.DrGramPluginsNoSettings), Toast.LENGTH_SHORT).show();
        }
    }

    private void promptInstall() {
        EditText input = new EditText(getContext());
        input.setSingleLine(true);
        input.setHint("https://…/plugin.plugin");
        input.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(getParentActivity())
                .setTitle(LocaleController.getString(R.string.DrGramPluginsInstall))
                .setMessage(LocaleController.getString(R.string.DrGramPluginsTrustWarning))
                .setView(input)
                .setPositiveButton(LocaleController.getString(R.string.DrGramPluginsInstall), (dialog, which) ->
                        confirmInstall(input.getText().toString().trim(), null))
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .show();
    }

    private void promptRepository() {
        EditText input = new EditText(getContext());
        input.setSingleLine(true);
        input.setHint("https://raw.githubusercontent.com/owner/repo/main/extera-plugins.json");
        input.setInputType(InputType.TYPE_TEXT_VARIATION_URI);
        new AlertDialog.Builder(getParentActivity())
                .setTitle(LocaleController.getString(R.string.DrGramPluginsAddRepository))
                .setView(input)
                .setPositiveButton(LocaleController.getString(R.string.DrGramPluginsAddRepository), (dialog, which) -> {
                    boolean added = DrGramPluginManager.addRepository(getContext(), input.getText().toString().trim());
                    Toast.makeText(getContext(), added ? LocaleController.getString(R.string.DrGramPluginsRepositoryAdded) :
                            LocaleController.getString(R.string.DrGramPluginsRepositoryInvalid), Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .show();
    }

    private void browseRepositories() {
        Set<String> repositories = DrGramPluginManager.getRepositories(getContext());
        if (repositories.isEmpty()) {
            promptRepository();
            return;
        }
        String[] urls = repositories.toArray(new String[0]);
        new AlertDialog.Builder(getParentActivity())
                .setTitle(LocaleController.getString(R.string.DrGramPluginsBrowse))
                .setItems(urls, (dialog, which) -> DrGramPluginManager.fetchCatalog(urls[which], result -> {
                    if (!result.success) {
                        Toast.makeText(getContext(), result.message, Toast.LENGTH_LONG).show();
                    } else {
                        showCatalog(result.data);
                    }
                }))
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .show();
    }

    private void showCatalog(String json) {
        try {
            JSONObject catalog = new JSONObject(json);
            JSONArray plugins = catalog.optJSONArray("plugins");
            if (plugins == null || plugins.length() == 0) {
                Toast.makeText(getContext(), LocaleController.getString(R.string.DrGramPluginsCatalogEmpty), Toast.LENGTH_SHORT).show();
                return;
            }
            ArrayList<JSONObject> entries = new ArrayList<>();
            ArrayList<String> labels = new ArrayList<>();
            for (int i = 0; i < plugins.length(); i++) {
                JSONObject item = plugins.optJSONObject(i);
                if (item == null) continue;
                entries.add(item);
                labels.add(item.optString("name", item.optString("id")) + " · v" + item.optString("version", "?") +
                        "\n" + item.optString("description", ""));
            }
            new AlertDialog.Builder(getParentActivity())
                    .setTitle(catalog.optString("name", "Plugin catalog"))
                    .setItems(labels.toArray(new CharSequence[0]), (dialog, which) -> {
                        JSONObject item = entries.get(which);
                        confirmInstall(item.optString("download_url"), item.optString("name", item.optString("id")));
                    })
                    .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                    .show();
        } catch (Exception error) {
            FileLog.e(error);
        }
    }

    private void confirmInstall(String url, String name) {
        if (url == null || !url.startsWith("https://")) {
            Toast.makeText(getContext(), LocaleController.getString(R.string.DrGramPluginsRepositoryInvalid), Toast.LENGTH_SHORT).show();
            return;
        }
        new AlertDialog.Builder(getParentActivity())
                .setTitle(name == null ? LocaleController.getString(R.string.DrGramPluginsInstall) : name)
                .setMessage(LocaleController.getString(R.string.DrGramPluginsTrustWarning))
                .setPositiveButton(LocaleController.getString(R.string.DrGramPluginsInstall), (dialog, which) -> {
                    Toast.makeText(getContext(), LocaleController.getString(R.string.DrGramPluginsDownloading), Toast.LENGTH_SHORT).show();
                    DrGramPluginManager.installFromUrl(getContext(), url, result -> {
                        Toast.makeText(getContext(), result.success ? LocaleController.getString(R.string.DrGramPluginsInstalledToast) :
                                result.message, Toast.LENGTH_LONG).show();
                        refreshInstalled();
                    });
                })
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .show();
    }

    private void reloadPlugins() {
        DrGramPluginManager.reloadPlugins(getContext());
        refreshInstalled();
        Toast.makeText(getContext(), LocaleController.getString(R.string.DrGramPluginsReloaded), Toast.LENGTH_SHORT).show();
    }
}

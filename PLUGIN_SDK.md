# DoctorGram Plugin SDK

DoctorGram plugins are Python 3.11 files with the `.plugin` extension. They are installed into the app-private `files/doctorgram/plugins` directory.

## Minimal plugin

```python
from base_plugin import BasePlugin
from ui.settings import Header, Switch, Selector

__id__ = "hello_world"
__name__ = "Hello World"
__description__ = "Example DoctorGram plugin"
__author__ = "@your_name"
__version__ = "1.0.0"
__category__ = "Utilities"
__app_version__ = ">=13.4.6"
__sdk_version__ = ">=1.0.0"

class HelloWorldPlugin(BasePlugin):
    def on_plugin_load(self):
        self.add_hook("app_resumed", self.on_app_resumed)

    def on_app_resumed(self, event):
        self.log("DoctorGram was resumed")

    def create_settings(self):
        return [
            Header("General"),
            Switch("enabled", "Enable greeting", default=True),
            Selector("style", "Greeting style", ["Quiet", "Normal"], default=1),
        ]
```

## API

- Lifecycle: `on_plugin_load()`, `on_plugin_unload()`.
- Events: `app_resumed`, `fragment_visible` (payload contains `screen`).
- Hooks: `add_hook(event, callback)`, `remove_hook(event, callback)`.
- Settings: `get_setting`, `set_setting`, `Header`, `Switch`, `Selector`, `Text`.
- Helpers: `android_utils.log`, `android_utils.toast`, `android_utils.run_on_ui`.

## Repository index

A Git repository may publish an HTTPS `extera-plugins.json` index:

```json
{
  "schema": 1,
  "name": "Example plugins",
  "author": "@your_name",
  "plugins": [
    {
      "id": "hello_world",
      "name": "Hello World",
      "description": "An example plugin",
      "author": "@your_name",
      "version": "1.0.0",
      "category": "Utilities",
      "file": "plugins/hello_world.plugin"
    }
  ]
}
```

The index's `file` path is resolved relative to the index URL. HTTPS only; plugin file size is limited to 2 MB.

## Security and current scope

Plugins execute inside DoctorGram and have the permissions and data access of the app. There is no separate operating-system sandbox. The manager warns before installation and checks metadata and Python syntax, but those checks do not make untrusted code safe.

This first SDK version provides lifecycle/event hooks and plugin settings. It does not yet provide arbitrary Xposed-style interception of Java methods or automatic PyPI dependency installation.

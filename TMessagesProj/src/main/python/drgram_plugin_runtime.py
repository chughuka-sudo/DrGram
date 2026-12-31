import ast
import importlib.machinery
import importlib.util
import json
import os
import re
import shutil
import sys
import threading
import traceback

SDK_VERSION = "1.0.0"
_METADATA_FIELDS = ("__id__", "__name__", "__description__", "__author__", "__version__", "__category__", "__icon__", "__app_version__", "__sdk_version__")
_ID_RE = re.compile(r"^[a-zA-Z0-9_.-]{2,64}$")
_LOCK = threading.RLock()
_PLUGIN_DIR = None
_STATE_FILE = None
_SETTINGS_FILE = None
_ENABLED = {}
_SETTINGS = {}
_LOADED = {}
_ERRORS = {}
_HOOKS = {}


class BasePlugin:
    """Base class for DoctorGram Python plugins."""

    def __init__(self):
        self.plugin_id = ""
        self._registered_hooks = []

    def on_plugin_load(self):
        pass

    def on_plugin_unload(self):
        pass

    def create_settings(self):
        return []

    def add_hook(self, event_name, callback):
        if not isinstance(event_name, str) or not callable(callback):
            raise TypeError("add_hook expects an event name and a callable")
        with _LOCK:
            _HOOKS.setdefault(event_name, []).append((self.plugin_id, callback))
            self._registered_hooks.append((event_name, callback))

    def remove_hook(self, event_name, callback):
        with _LOCK:
            _HOOKS[event_name] = [
                item for item in _HOOKS.get(event_name, [])
                if not (item[0] == self.plugin_id and item[1] == callback)
            ]
            self._registered_hooks = [
                item for item in self._registered_hooks if item != (event_name, callback)
            ]

    def get_setting(self, key, default=None):
        return _SETTINGS.get(self.plugin_id, {}).get(key, default)

    def set_setting(self, key, value):
        if not isinstance(key, str):
            raise TypeError("Setting keys must be strings")
        _SETTINGS.setdefault(self.plugin_id, {})[key] = value
        _save_json(_SETTINGS_FILE, _SETTINGS)

    def log(self, message):
        print("[DoctorGram plugin:{}] {}".format(self.plugin_id, message))


def initialize(plugin_dir):
    global _PLUGIN_DIR, _STATE_FILE, _SETTINGS_FILE, _ENABLED, _SETTINGS
    with _LOCK:
        _PLUGIN_DIR = os.path.abspath(plugin_dir)
        os.makedirs(_PLUGIN_DIR, exist_ok=True)
        _STATE_FILE = os.path.join(_PLUGIN_DIR, "plugin_state.json")
        _SETTINGS_FILE = os.path.join(_PLUGIN_DIR, "plugin_settings.json")
        _ENABLED = _load_json(_STATE_FILE, {})
        _SETTINGS = _load_json(_SETTINGS_FILE, {})
        if _PLUGIN_DIR not in sys.path:
            sys.path.insert(0, _PLUGIN_DIR)
    return json.dumps({"ok": True, "sdk_version": SDK_VERSION})


def _load_json(path, default):
    try:
        with open(path, "r", encoding="utf-8") as stream:
            value = json.load(stream)
            return value if isinstance(value, dict) else default
    except Exception:
        return default


def _save_json(path, value):
    if not path:
        return
    temp = path + ".tmp"
    with open(temp, "w", encoding="utf-8") as stream:
        json.dump(value, stream, ensure_ascii=False, indent=2)
    os.replace(temp, path)


def _read_metadata(path):
    if not _PLUGIN_DIR:
        raise RuntimeError("Plugin engine is not initialized")
    with open(path, "r", encoding="utf-8") as stream:
        source = stream.read(2 * 1024 * 1024 + 1)
    if len(source.encode("utf-8")) > 2 * 1024 * 1024:
        raise ValueError("Plugin is larger than 2 MB")
    tree = ast.parse(source, filename=path)
    values = {}
    has_plugin_class = False
    for node in tree.body:
        if isinstance(node, (ast.Assign, ast.AnnAssign)):
            targets = node.targets if isinstance(node, ast.Assign) else [node.target]
            for target in targets:
                if isinstance(target, ast.Name) and target.id in _METADATA_FIELDS + ("__requirements__",):
                    try:
                        values[target.id] = ast.literal_eval(node.value)
                    except Exception:
                        raise ValueError("Metadata fields must use literal values")
        elif isinstance(node, ast.ClassDef):
            if any((isinstance(base, ast.Name) and base.id == "BasePlugin") or
                   (isinstance(base, ast.Attribute) and base.attr == "BasePlugin") for base in node.bases):
                has_plugin_class = True
    plugin_id = values.get("__id__")
    name = values.get("__name__")
    if not isinstance(plugin_id, str) or not _ID_RE.fullmatch(plugin_id):
        raise ValueError("Missing or invalid __id__")
    if not isinstance(name, str) or not name.strip():
        raise ValueError("Missing __name__")
    if not has_plugin_class:
        raise ValueError("Plugin must define a class inheriting from BasePlugin")
    return source, {
        "id": plugin_id, "name": name.strip(),
        "description": str(values.get("__description__", "")),
        "author": str(values.get("__author__", "Unknown")),
        "version": str(values.get("__version__", "1.0.0")),
        "category": str(values.get("__category__", "Other")),
        "icon": str(values.get("__icon__", "")),
        "app_version": str(values.get("__app_version__", "")),
        "sdk_version": str(values.get("__sdk_version__", "")),
        "requirements": values.get("__requirements__", []),
    }


def validate_plugin_file(path):
    try:
        _, metadata = _read_metadata(path)
        return json.dumps({"ok": True, "plugin": metadata}, ensure_ascii=False)
    except Exception as error:
        return json.dumps({"ok": False, "error": str(error)}, ensure_ascii=False)


def install_plugin(path):
    try:
        _, metadata = _read_metadata(path)
        target = os.path.abspath(os.path.join(_PLUGIN_DIR, metadata["id"] + ".plugin"))
        if os.path.commonpath([_PLUGIN_DIR, target]) != _PLUGIN_DIR:
            raise ValueError("Invalid plugin path")
        shutil.copyfile(path, target)
        _ENABLED[metadata["id"]] = True
        _save_json(_STATE_FILE, _ENABLED)
        load_plugin(metadata["id"])
        return json.dumps({"ok": True, "plugin": metadata, "error": _ERRORS.get(metadata["id"], "")}, ensure_ascii=False)
    except Exception as error:
        return json.dumps({"ok": False, "error": str(error)}, ensure_ascii=False)


def _module_name(plugin_id):
    return "doctorgram_plugin_" + re.sub(r"[^a-zA-Z0-9_]", "_", plugin_id)


def load_plugin(plugin_id):
    if plugin_id in _LOADED:
        return True
    path = os.path.join(_PLUGIN_DIR, plugin_id + ".plugin")
    try:
        _, metadata = _read_metadata(path)
        loader = importlib.machinery.SourceFileLoader(_module_name(plugin_id), path)
        spec = importlib.util.spec_from_loader(loader.name, loader)
        if spec is None:
            raise ImportError("Could not create plugin module")
        module = importlib.util.module_from_spec(spec)
        sys.modules[loader.name] = module
        loader.exec_module(module)
        plugin_class = next((
            value for value in vars(module).values()
            if isinstance(value, type) and value is not BasePlugin and issubclass(value, BasePlugin)
        ), None)
        if plugin_class is None:
            raise TypeError("No BasePlugin subclass found")
        instance = plugin_class()
        instance.plugin_id = plugin_id
        _LOADED[plugin_id] = {"instance": instance, "module": module, "meta": metadata}
        instance.on_plugin_load()
        _ERRORS.pop(plugin_id, None)
        return True
    except Exception:
        _ERRORS[plugin_id] = traceback.format_exc(limit=8)
        _unload(plugin_id)
        return False


def _unload(plugin_id):
    entry = _LOADED.pop(plugin_id, None)
    if not entry:
        return
    instance = entry["instance"]
    try:
        instance.on_plugin_unload()
    except Exception:
        _ERRORS[plugin_id] = traceback.format_exc(limit=8)
    for event_name, callback in list(instance._registered_hooks):
        _HOOKS[event_name] = [
            item for item in _HOOKS.get(event_name, [])
            if not (item[0] == plugin_id and item[1] == callback)
        ]
    module = entry.get("module")
    if module:
        sys.modules.pop(module.__name__, None)


def load_enabled_plugins():
    if not _PLUGIN_DIR:
        raise RuntimeError("Plugin engine is not initialized")
    results = []
    for filename in sorted(os.listdir(_PLUGIN_DIR)):
        if filename.endswith(".plugin"):
            plugin_id = filename[:-7]
            if _ENABLED.get(plugin_id, True):
                results.append({"id": plugin_id, "loaded": load_plugin(plugin_id)})
    return json.dumps(results)


def set_enabled(plugin_id, enabled):
    try:
        if not _ID_RE.fullmatch(plugin_id):
            raise ValueError("Invalid plugin id")
        _ENABLED[plugin_id] = bool(enabled)
        _save_json(_STATE_FILE, _ENABLED)
        if enabled and not load_plugin(plugin_id):
            return json.dumps({"ok": False, "error": _ERRORS.get(plugin_id, "Plugin failed to load")})
        if not enabled:
            _unload(plugin_id)
        return json.dumps({"ok": True, "enabled": bool(enabled)})
    except Exception as error:
        return json.dumps({"ok": False, "error": str(error)})


def uninstall_plugin(plugin_id):
    try:
        if not _ID_RE.fullmatch(plugin_id):
            raise ValueError("Invalid plugin id")
        _unload(plugin_id)
        path = os.path.join(_PLUGIN_DIR, plugin_id + ".plugin")
        if os.path.exists(path):
            os.remove(path)
        _ENABLED.pop(plugin_id, None)
        _SETTINGS.pop(plugin_id, None)
        _save_json(_STATE_FILE, _ENABLED)
        _save_json(_SETTINGS_FILE, _SETTINGS)
        return json.dumps({"ok": True})
    except Exception as error:
        return json.dumps({"ok": False, "error": str(error)})


def list_plugins():
    output = []
    if not _PLUGIN_DIR:
        return "[]"
    for filename in sorted(os.listdir(_PLUGIN_DIR)):
        if not filename.endswith(".plugin"):
            continue
        path = os.path.join(_PLUGIN_DIR, filename)
        try:
            _, metadata = _read_metadata(path)
            metadata["enabled"] = bool(_ENABLED.get(metadata["id"], True))
            metadata["loaded"] = metadata["id"] in _LOADED
            metadata["error"] = _ERRORS.get(metadata["id"], "")
            output.append(metadata)
        except Exception as error:
            output.append({"id": filename[:-7], "name": filename, "enabled": False, "loaded": False, "error": str(error)})
    return json.dumps(output, ensure_ascii=False)


def emit(event_name, payload_json="{}"):
    try:
        payload = json.loads(payload_json or "{}")
    except Exception:
        payload = {"raw": str(payload_json)}
    callbacks = list(_HOOKS.get(event_name, []))
    failures = []
    for plugin_id, callback in callbacks:
        try:
            callback(payload)
        except Exception:
            failures.append({"id": plugin_id, "error": traceback.format_exc(limit=5)})
            _ERRORS[plugin_id] = traceback.format_exc(limit=8)
    return json.dumps({"called": len(callbacks), "errors": failures}, ensure_ascii=False)


def settings_for(plugin_id):
    entry = _LOADED.get(plugin_id)
    if not entry:
        return "[]"
    try:
        settings = entry["instance"].create_settings() or []
        result = []
        for item in settings:
            data = item.to_dict() if hasattr(item, "to_dict") else dict(item) if isinstance(item, dict) else None
            if data is None:
                continue
            if data.get("type") == "switch":
                data["value"] = _SETTINGS.get(plugin_id, {}).get(data.get("key"), data.get("default", False))
            elif data.get("type") == "selector":
                data["value"] = _SETTINGS.get(plugin_id, {}).get(data.get("key"), data.get("default", 0))
            result.append(data)
        return json.dumps(result, ensure_ascii=False)
    except Exception:
        return json.dumps([{"type": "text", "text": "Settings error: " + traceback.format_exc(limit=4)}], ensure_ascii=False)


def set_setting(plugin_id, key, value):
    try:
        entry = _LOADED.get(plugin_id)
        if not entry:
            raise ValueError("Plugin is not enabled")
        settings = entry["instance"].create_settings() or []
        allowed = {item.key: item for item in settings if hasattr(item, "key")}
        item = allowed.get(key)
        if item is None or item.kind not in ("switch", "selector"):
            raise ValueError("Unknown setting")
        if item.kind == "switch" and not isinstance(value, bool):
            raise ValueError("Expected a boolean setting")
        if item.kind == "selector" and (
            not isinstance(value, int) or value < 0 or value >= len(item.values.get("items", []))
        ):
            raise ValueError("Invalid selector value")
        _SETTINGS.setdefault(plugin_id, {})[key] = value
        _save_json(_SETTINGS_FILE, _SETTINGS)
        return json.dumps({"ok": True})
    except Exception as error:
        return json.dumps({"ok": False, "error": str(error)})

class _Setting:
    def __init__(self, kind, key=None, text="", **values):
        self.kind, self.key, self.text, self.values = kind, key, text, values

    def to_dict(self):
        result = {"type": self.kind, "text": self.text}
        if self.key is not None:
            result["key"] = self.key
        result.update(self.values)
        return result


def Header(text):
    return _Setting("header", text=text)


def Switch(key, text, default=False):
    return _Setting("switch", key=key, text=text, default=bool(default))


def Selector(key, text, items, default=0):
    return _Setting("selector", key=key, text=text, items=list(items), default=int(default))


def Text(text):
    return _Setting("text", text=text)

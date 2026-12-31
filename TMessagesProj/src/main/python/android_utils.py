def log(message):
    print("[DoctorGram plugin] {}".format(message))


def run_on_ui(callback):
    from java import jclass
    AndroidUtilities = jclass("org.telegram.messenger.AndroidUtilities")
    AndroidUtilities.runOnUIThread(callback)


def toast(message, long=False):
    from java import jclass
    Toast = jclass("android.widget.Toast")
    AndroidUtilities = jclass("org.telegram.messenger.AndroidUtilities")
    ApplicationLoader = jclass("org.telegram.messenger.ApplicationLoader")
    length = Toast.LENGTH_LONG if long else Toast.LENGTH_SHORT
    AndroidUtilities.runOnUIThread(
        lambda: Toast.makeText(ApplicationLoader.applicationContext, str(message), length).show()
    )

# Patches the decoded Froyo Launcher APK (apktool output in sys.argv[1]):
#  1. registers GBSystemBridge as window.GBSys next to GBSms (real RAM / running services),
#  2. switches off the two native AlertDialogs (the 2.2 theme shows its own),
#  3. adds the permissions GBSystemBridge needs.
import pathlib, re, sys

root = pathlib.Path(sys.argv[1])

def find(name):
    hits = list(root.glob(f'smali*/net/gingerbread/launcher/{name}'))
    assert len(hits) == 1, (name, hits)
    return hits[0]

# 1. window.GBSys
main = find('MainActivity.smali')
s = main.read_text()
init = re.search(r'invoke-direct \{(\w+), (\w+), (\w+)\}, Lnet/gingerbread/launcher/GBSmsBridge;-><init>\(Landroid/app/Activity;Landroid/webkit/WebView;\)V', s)
assert init, 'GBSmsBridge init not found'
obj, this, web = init.groups()
anchor = re.search(r'const-string (\w+), "GBSms"\s*\n(?:\s*\.line \d+\s*\n)?\s*invoke-virtual \{' + web + r', ' + obj + r', \1\}, Landroid/webkit/WebView;->addJavascriptInterface\(Ljava/lang/Object;Ljava/lang/String;\)V\n', s)
assert anchor, 'GBSms registration not found'
name = anchor.group(1)
ind = '    '
add = (f'\n{ind}new-instance {obj}, Lnet/gingerbread/launcher/GBSystemBridge;\n'
       f'\n{ind}invoke-direct {{{obj}, {this}}}, Lnet/gingerbread/launcher/GBSystemBridge;-><init>(Landroid/app/Activity;)V\n'
       f'\n{ind}const-string {name}, "GBSys"\n'
       f'\n{ind}invoke-virtual {{{web}, {obj}, {name}}}, Landroid/webkit/WebView;->addJavascriptInterface(Ljava/lang/Object;Ljava/lang/String;)V\n')
s = s[:anchor.end()] + add + s[anchor.end():]

# 2a. "Messages and email" native dialog off
def stub(text, signature):
    m = re.search(re.escape(signature) + r'\s*\n(\s*)\.(locals|registers) \d+\s*\n', text)
    assert m, signature
    return text[:m.end()] + f'\n{m.group(1)}return-void\n' + text[m.end():]
s = stub(s, '.method private offerNotificationAccess()V')
main.write_text(s)

# 2b. "Recents key" native dialog off
five = find('GBSmsBridge$5.smali')
five.write_text(stub(five.read_text(), '.method public run()V'))

# 3. permissions
man = root / 'AndroidManifest.xml'
m = man.read_text()
perms = ['android.permission.KILL_BACKGROUND_PROCESSES', 'android.permission.PACKAGE_USAGE_STATS']
lines = ''.join(f'    <uses-permission android:name="{p}"/>\n' for p in perms if p not in m)
m = re.sub(r'(<uses-permission )', lines.replace('\\', '\\\\') + r'\1', m, count=1)
man.write_text(m)
print('patched', main, five)

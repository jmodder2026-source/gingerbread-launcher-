# Android 4.4.2 (HTC Desire 320) and up: minSdk 19, and the launcher turns with the phone.
import pathlib, re, sys
root = pathlib.Path(sys.argv[1])
yml = root / 'apktool.yml'
y = yml.read_text()
y, n = re.subn(r"minSdkVersion: '?\d+'?", "minSdkVersion: '19'", y)
assert n == 1, 'minSdkVersion not found'
yml.write_text(y)
man = root / 'AndroidManifest.xml'
m = man.read_text()
m, n = re.subn(r'android:screenOrientation="[^"]*"', 'android:screenOrientation="fullUser"', m)
print('orientation attrs', n)
# Android 4.4 lacks android:resumeWhilePausing (harmless) - keep. minSdk in the manifest itself if present:
m = re.sub(r'android:minSdkVersion="\d+"', 'android:minSdkVersion="19"', m)
man.write_text(m)
print('kitkat patch ok')

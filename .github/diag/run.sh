#!/usr/bin/env bash
UA="SchrittzaehlerDiag/1.0 (https://github.com/robertobamberger2004-collab/Schrittz-hler-)"
OUT=diag_out; mkdir -p $OUT
R=https://routing.openstreetmap.de/routed-foot/route/v1/foot
q() { curl -sS -A "$UA" -m 120 "$1" | python3 -c "
import json,sys
try: d=json.load(sys.stdin)
except Exception as e: print('  kein JSON'); sys.exit()
print('  code:',d.get('code'),'|',(d.get('message') or '')[:90])
rs=d.get('routes') or []
if rs: print('  km: %.0f'%(rs[0]['distance']/1000))
for w in d.get('waypoints') or []: print('  wp:',w.get('location'),'snap_m=%.0f'%w.get('distance',0))
"; }
echo "=== radiuses ==="
echo "Hamburg->Tokio (radiuses 1000)"; q "$R/9.9937,53.5511;139.6917,35.6895?overview=false&radiuses=1000;1000"
echo "Hamburg->Reykjavik (radiuses 1000)"; q "$R/9.9937,53.5511;-21.9426,64.1466?overview=false&radiuses=1000;1000"
echo "Hamburg->Kairo (radiuses 1000)"; q "$R/9.9937,53.5511;31.2357,30.0444?overview=false&radiuses=1000;1000"
echo "Hamburg->Lissabon (radiuses 1000)"; q "$R/9.9937,53.5511;-9.1393,38.7223?overview=false&radiuses=1000;1000"
echo "Hamburg->Sydney (radiuses 1000)"; q "$R/9.9937,53.5511;151.2093,-33.8688?overview=false&radiuses=1000;1000"
echo "Hamburg->Sylt Westerland (Insel)"; q "$R/9.9937,53.5511;8.3071,54.9079?overview=false&radiuses=1000;1000"
echo "Hamburg->Kapstadt"; q "$R/9.9937,53.5511;18.4241,-33.9249?overview=false&radiuses=1000;1000"

echo; echo "=== MapLibre Versionen ==="
curl -sS -m 30 https://repo.maven.apache.org/maven2/org/maplibre/gl/android-sdk/maven-metadata.xml | grep "<version>" | sed 's/ *<[/]*version>//g' | tail -45 | tr '\n' ' '; echo
V=$(curl -sS -m 30 https://repo.maven.apache.org/maven2/org/maplibre/gl/android-sdk/maven-metadata.xml | grep "<version>" | sed 's/ *<[/]*version>//g' | grep -v -E "globe|pre|beta|alpha|rc|SNAPSHOT" | tail -1)
echo "gewählte stabile Version: $V"
B=https://repo.maven.apache.org/maven2/org/maplibre/gl/android-sdk/$V
curl -sS -m 30 "$B/android-sdk-$V.pom" -o $OUT/ml.pom -w "pom http=%{http_code}\n"
grep -E "artifactId|<version>|scope" $OUT/ml.pom | tr -s ' ' | tr '\n' ' ' | cut -c1-900; echo
curl -sS -m 30 "$B/android-sdk-$V.module" -o $OUT/ml.module -w "module http=%{http_code}\n"
python3 - <<'PY'
import json
try:
    m=json.load(open("diag_out/ml.module"))
    for v in m.get("variants",[])[:2]:
        print(" variant",v["name"], {k:v["attributes"][k] for k in v["attributes"] if "android" in k or "jvm" in k or "kotlin" in k or "category" in k})
except Exception as e: print("module parse:",e)
PY
curl -sS -m 120 "$B/android-sdk-$V.aar" -o $OUT/ml.aar -w "aar http=%{http_code} size=%{size_download}\n"
mkdir -p $OUT/aar && cd $OUT/aar && unzip -q -o ../ml.aar && ls | head -20 && grep -E "minSdk|package" AndroidManifest.xml | head -3
unzip -q -o classes.jar -d cls
for c in MapLibre maps/MapView maps/MapLibreMap maps/Style maps/MapLibreMapOptions style/sources/GeoJsonSource style/layers/LineLayer style/layers/CircleLayer style/layers/SymbolLayer style/layers/PropertyFactory camera/CameraUpdateFactory camera/CameraPosition geometry/LatLng geometry/LatLngBounds offline/OfflineManager; do
  f="cls/org/maplibre/android/$c.class"; [ -f "$f" ] && echo "OK  $c" || echo "FEHLT $c"
done
ls cls/org/maplibre/android | head -30
python3 - <<'PY'
import struct
d=open("cls/org/maplibre/android/MapLibre.class","rb").read(8); print("MapLibre.class major:", struct.unpack(">H",d[6:8])[0], "(61=Java17, 55=Java11, 52=Java8)")
PY
javap -cp cls -public org.maplibre.android.MapLibre | head -12
javap -cp cls -public org.maplibre.android.maps.MapLibreMap | grep -E "addOnMapClickListener|addOnMapLongClickListener|animateCamera|setStyle|getUiSettings|setCameraPosition|getCameraPosition|getProjection|setMinZoomPreference" | head
javap -cp cls -public org.maplibre.android.maps.Style\$Builder | head -14
javap -cp cls -public org.maplibre.android.style.sources.GeoJsonSource | grep -E "GeoJsonSource\(|setGeoJson" | head
javap -cp cls -public org.maplibre.android.offline.OfflineManager | grep -E "setMaximumAmbientCacheSize|getInstance" | head
echo done

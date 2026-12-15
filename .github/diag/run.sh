#!/usr/bin/env bash
UA="SchrittzaehlerDiag/1.0 (https://github.com/robertobamberger2004-collab/Schrittz-hler-)"
OUT=diag_out; mkdir -p $OUT
N=https://routing.openstreetmap.de/routed-foot/nearest/v1/foot
echo "=== OSRM-Fuß Abdeckung: nearest (Radius egal, wir sehen die Snap-Distanz) ==="
python3 - <<'PY'
import json,urllib.request,time
UA="SchrittzaehlerDiag/1.0 (https://github.com/robertobamberger2004-collab/Schrittz-hler-)"
cities={"Hamburg":(9.99,53.55),"Moskau":(37.62,55.75),"Istanbul":(28.98,41.01),"Teheran":(51.39,35.69),"Delhi":(77.21,28.61),
"Peking":(116.41,39.90),"Bangkok":(100.50,13.76),"Singapur":(103.82,1.35),"Tokio":(139.69,35.69),"Seoul":(126.98,37.57),
"Dubai":(55.27,25.20),"Kairo":(31.24,30.04),"Nairobi":(36.82,-1.29),"Lagos":(3.38,6.52),"Johannesburg":(28.05,-26.20),
"Kapstadt":(18.42,-33.92),"Sydney":(151.21,-33.87),"Auckland":(174.76,-36.85),"Anchorage":(-149.9,61.22),"Vancouver":(-123.12,49.28),
"New York":(-74.01,40.71),"Mexiko-Stadt":(-99.13,19.43),"Bogota":(-74.07,4.71),"Lima":(-77.04,-12.05),"Sao Paulo":(-46.63,-23.55),
"Buenos Aires":(-58.38,-34.60),"Reykjavik":(-21.94,64.15),"London":(-0.13,51.51),"Rom":(12.50,41.90),"Honolulu":(-157.86,21.31),
"Ulan-Bator":(106.91,47.89),"Wladiwostok":(131.89,43.12),"Jakarta":(106.85,-6.21),"Manila":(120.98,14.60)}
for n,(lo,la) in cities.items():
    u=f"https://routing.openstreetmap.de/routed-foot/nearest/v1/foot/{lo},{la}?number=1"
    try:
        r=urllib.request.Request(u,headers={"User-Agent":UA}); d=json.load(urllib.request.urlopen(r,timeout=30))
        w=d["waypoints"][0]; print(f"{n:14s} snap_m={w['distance']:>9.0f}  -> {w['location']}")
    except Exception as e: print(f"{n:14s} FEHLER {str(e)[:60]}")
    time.sleep(0.4)
PY
echo; echo "=== Valhalla pedestrian (valhalla1.openstreetmap.de) ==="
v() { curl -sS -A "$UA" -m 120 -G "https://valhalla1.openstreetmap.de/route" --data-urlencode "json=$1" | python3 -c "
import sys,json
try: d=json.load(sys.stdin)
except Exception as e: print('  kein JSON'); sys.exit()
if 'trip' in d: print('  OK km=%.0f'%d['trip']['summary']['length'], 'shape chars:', len(d['trip']['legs'][0]['shape']))
else: print('  Fehler:', d.get('error_code'), d.get('error'), d.get('status'))
"; }
echo "Hamburg->Berlin"; v '{"locations":[{"lat":53.5511,"lon":9.9937},{"lat":52.52,"lon":13.405}],"costing":"pedestrian"}'
echo "Hamburg->Madrid"; v '{"locations":[{"lat":53.5511,"lon":9.9937},{"lat":40.4168,"lon":-3.7038}],"costing":"pedestrian"}'
echo "Hamburg->Tokio"; v '{"locations":[{"lat":53.5511,"lon":9.9937},{"lat":35.6895,"lon":139.6917}],"costing":"pedestrian"}'

echo; echo "=== MapLibre Versionen (Ende der Liste) ==="
curl -sS -m 30 https://repo.maven.apache.org/maven2/org/maplibre/gl/android-sdk/maven-metadata.xml | grep "<version>" | sed 's/ *<[/]*version>//g' | grep -v -E "pre|globe" | tail -8 | tr '\n' ' '; echo
V=13.8.0
B=https://repo.maven.apache.org/maven2/org/maplibre/gl/android-sdk/$V
curl -sS -m 120 "$B/android-sdk-$V.aar" -o $OUT/ml.aar -w "aar $V http=%{http_code}\n"
mkdir -p $OUT/aar && cd $OUT/aar && unzip -q -o ../ml.aar && unzip -q -o classes.jar -d cls
for c in maps.MapView maps.MapLibreMap maps.Style maps.UiSettings style.sources.GeoJsonSource style.layers.LineLayer style.layers.CircleLayer style.layers.SymbolLayer style.layers.PropertyFactory camera.CameraUpdateFactory camera.CameraPosition geometry.LatLng geometry.LatLngBounds offline.OfflineManager; do
  echo "##### $c"; javap -cp cls -public org.maplibre.android.$c 2>&1
done > ../javap.txt
wc -l ../javap.txt
echo done

#!/usr/bin/env bash
# Diagnose der kostenlosen Dienste für die Weltreise-Funktion. Läuft nur in GitHub Actions.
UA="SchrittzaehlerDiag/1.0 (https://github.com/robertobamberger2004-collab/Schrittz-hler-)"
OUT=diag_out; mkdir -p $OUT
R=https://routing.openstreetmap.de/routed-foot/route/v1/foot

probe() { # name url
  local name="$1" url="$2"
  local res; res=$(curl -sS -A "$UA" -m 170 -o "$OUT/$name.json" -w "%{http_code} t=%{time_total}s size=%{size_download}B" "$url" 2>&1)
  echo "### $name -> $res"
  python3 - "$OUT/$name.json" <<'PY'
import json,sys,collections
try:
    d=json.load(open(sys.argv[1]))
except Exception as e:
    print("   (kein JSON:", str(e)[:80], ")"); print("   ", open(sys.argv[1],errors="ignore").read()[:200].replace("\n"," ")); sys.exit()
print("   code:", d.get("code"), "| message:", (d.get("message") or "")[:100])
rs=d.get("routes") or []
if rs:
    r=rs[0]; print("   distance_km: %.1f  duration_h: %.1f"%(r["distance"]/1000, r["duration"]/3600))
    g=r.get("geometry")
    if isinstance(g,str): print("   geometry chars:", len(g))
    modes=collections.Counter(); dist=collections.Counter(); n=0
    for leg in r.get("legs",[]):
        for s in leg.get("steps",[]):
            n+=1; modes[s.get("mode")]+=1; dist[s.get("mode")]+=s.get("distance",0)
    if n: print("   steps:", n, "modes:", dict(modes), "dist_km_by_mode:", {k:round(v/1000,1) for k,v in dist.items()})
wp=d.get("waypoints") or []
for w in wp: print("   waypoint:", w.get("name"), w.get("location"), "snap_m=%.0f"%w.get("distance",0) if "distance" in w else "")
PY
}

echo "=== OSRM Fuß (routing.openstreetmap.de) ==="
probe t1_hh_berlin   "$R/9.9937,53.5511;13.405,52.52?overview=full&geometries=polyline6&steps=false"
probe t2_hh_madrid   "$R/9.9937,53.5511;-3.7038,40.4168?overview=full&geometries=polyline6&steps=false"
probe t3_hh_madrid_steps "$R/9.9937,53.5511;-3.7038,40.4168?overview=false&geometries=polyline6&steps=true"
probe t4_hh_istanbul "$R/9.9937,53.5511;28.9784,41.0082?overview=full&geometries=polyline6&steps=false"
probe t5_nyc_la      "$R/-74.006,40.7128;-118.2437,34.0522?overview=full&geometries=polyline6&steps=false"
probe t6_london_paris_steps "$R/-0.1278,51.5074;2.3522,48.8566?overview=full&geometries=polyline6&steps=true"
probe t7_hh_tokyo    "$R/9.9937,53.5511;139.6917,35.6895?overview=full&geometries=polyline6&steps=false"
probe t8_ocean       "$R/-30.0,40.0;9.9937,53.5511?overview=full&geometries=polyline6&steps=false&radiuses=1000;1000"
probe t9_hh_reykjavik "$R/9.9937,53.5511;-21.9426,64.1466?overview=full&geometries=polyline6&steps=false"
probe t10_hh_berlin_radius "$R/9.9937,53.5511;13.405,52.52?overview=full&geometries=polyline6&steps=false&radiuses=1000;1000"

echo; echo "=== Nominatim ==="
curl -sS -A "$UA" -m 30 "https://nominatim.openstreetmap.org/search?q=Hamburg&format=jsonv2&limit=2&accept-language=de" -o $OUT/nom_search.json -w "search http=%{http_code}\n"; head -c 400 $OUT/nom_search.json; echo
sleep 2
curl -sS -A "$UA" -m 30 "https://nominatim.openstreetmap.org/reverse?lat=53.5511&lon=9.9937&zoom=17&format=jsonv2&accept-language=de" -o $OUT/nom_rev.json -w "reverse http=%{http_code}\n"; head -c 600 $OUT/nom_rev.json; echo
sleep 2
curl -sS -A "$UA" -m 30 "https://nominatim.openstreetmap.org/reverse?lat=48.8566&lon=2.3522&zoom=10&format=jsonv2&accept-language=de&addressdetails=1" -o $OUT/nom_rev10.json -w "reverse z10 http=%{http_code}\n"; head -c 600 $OUT/nom_rev10.json; echo

echo; echo "=== OpenFreeMap ==="
for s in positron liberty bright; do
  curl -sS -A "$UA" -m 30 "https://tiles.openfreemap.org/styles/$s" -o $OUT/style_$s.json -w "style $s http=%{http_code} size=%{size_download}\n"
done
curl -sS -A "$UA" -m 30 "https://tiles.openfreemap.org/planet" -o $OUT/tilejson.json -w "tilejson http=%{http_code} size=%{size_download}\n"; head -c 500 $OUT/tilejson.json; echo
python3 - <<'PY'
import json
d=json.load(open("diag_out/style_positron.json"))
print("positron: glyphs=",d.get("glyphs")," sprite=",d.get("sprite")," sources=",list(d.get("sources",{}).keys())," layers=",len(d.get("layers",[])))
for k,v in d.get("sources",{}).items(): print("  source",k,{x:v[x] for x in v if x in("type","url","tiles","attribution")})
fonts=set()
for l in d["layers"]:
    tf=l.get("layout",{}).get("text-font")
    if tf: fonts.add(str(tf))
print("fonts:",fonts)
PY

echo; echo "=== Maven Central Metadaten ==="
for p in org/maplibre/gl/android-sdk org/jetbrains/kotlinx/kotlinx-serialization-json org/maplibre/gl/android-plugin-annotation-v9; do
  echo "# $p"; curl -sS -m 30 "https://repo.maven.apache.org/maven2/$p/maven-metadata.xml" | grep -E "<latest>|<release>" ; 
done
echo done

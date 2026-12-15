// 把前端区县边界 GeoJSON 导出成 PostgreSQL 导入 SQL（只含石家庄市）
// 用法: node scripts/export-districts-sql.mjs > out.sql
import { readFile, writeFile } from 'node:fs/promises'
import { dirname, resolve } from 'node:path'
import { fileURLToPath } from 'node:url'

const ROOT = resolve(dirname(fileURLToPath(import.meta.url)), '..')
const SRC = resolve(ROOT, 'build/districts/shijiazhuang-districts.geojson')
const OUT = resolve(ROOT, 'build/districts/shijiazhuang-districts.sql')

const gj = JSON.parse(await readFile(SRC, 'utf8'))

/** VARCHAR(64) 的 center 字段沿用库里的 " (2:lng,lat) " 写法 */
const centerText = (c) => (c ? `(2:${c[0]},${c[1]})` : null)

const esc = (s) => String(s).replace(/'/g, "''")

const values = gj.features.map((f) => {
  const p = f.properties
  const geom = JSON.stringify(f.geometry).replace(/'/g, "''")
  const center = centerText(p.center)
  return `  (ST_Multi(ST_SetSRID(ST_GeomFromGeoJSON('${geom}'), 4326)), '${esc(p.code)}', '${esc(p.name)}', 'district', ${center ? `'${center}'` : 'NULL'}, 'datav:130100_full')`
})

const sql = `-- 石家庄市行政区划导入（来源: DataV GeoAtlas 130100_full.json）
-- 执行: docker exec -i postgis psql -U postgres -d gisdb -v ON_ERROR_STOP=1 < shijiazhuang-districts.sql
SET client_min_messages = warning;
SET client_encoding = 'UTF8';

BEGIN;

-- 1) 清空旧的实验数据（原 county_boundary 只有行唐县 1 条）
TRUNCATE TABLE public.county_boundary RESTART IDENTITY;
TRUNCATE TABLE public.city_boundary RESTART IDENTITY;

-- 2) 导入 22 个区县（全部有监测点，含省直管辛集市 130181）
INSERT INTO public.county_boundary (geom, adcode, name, level, center, site) VALUES
${values.join(',\n')};

-- 3) 市界：由区县并集生成，保证与区县完全自洽
INSERT INTO public.city_boundary (geom, adcode, name, level, center, site)
SELECT ST_Multi(ST_Union(geom)), '130100', '石家庄市', 'city', '(2:114.514976,38.042007)', 'union:county_boundary'
FROM public.county_boundary;

-- 4) 索引规范化（原来分别是 130125_pkey / Validoutput_pkey 等实验留下的名字）
ALTER TABLE public.county_boundary DROP CONSTRAINT IF EXISTS "130125_pkey";
DROP INDEX IF EXISTS public.sidx_130125_geom;
ALTER TABLE public.county_boundary ADD CONSTRAINT county_boundary_pkey PRIMARY KEY (id);
CREATE INDEX county_boundary_geom_idx ON public.county_boundary USING gist (geom);
CREATE UNIQUE INDEX county_boundary_adcode_uk ON public.county_boundary (adcode);

ALTER TABLE public.city_boundary DROP CONSTRAINT IF EXISTS "Validoutput_pkey";
DROP INDEX IF EXISTS public.sidx_Validoutput_geom;
ALTER TABLE public.city_boundary ADD CONSTRAINT city_boundary_pkey PRIMARY KEY (id);
CREATE INDEX city_boundary_geom_idx ON public.city_boundary USING gist (geom);
CREATE UNIQUE INDEX city_boundary_adcode_uk ON public.city_boundary (adcode);

COMMIT;

-- 5) 省级数据修有效性：单独执行，失败不影响上面的石家庄数据
--    ST_MakeValid 可能返回 GeometryCollection，需要用 CollectionExtract 取多边形部分
UPDATE public.province_boundary
SET geom = ST_Multi(ST_CollectionExtract(ST_MakeValid(geom), 3))::geometry(MultiPolygon, 4326)
WHERE NOT ST_IsValid(geom);

-- 6) 校验输出（注意：JS 模板字符串里 \\echo 才输出 \echo）
\\echo '--- rows ---'
SELECT 'county' AS t, count(*) AS n FROM public.county_boundary
UNION ALL SELECT 'city', count(*) FROM public.city_boundary
UNION ALL SELECT 'province', count(*) FROM public.province_boundary;
\\echo '--- area (km2) ---'
SELECT round(SUM(ST_Area(geom::geography))/1e6) AS county_sum_km2 FROM public.county_boundary;
SELECT round(ST_Area(geom::geography)/1e6) AS city_km2 FROM public.city_boundary;
\\echo '--- invalid geoms ---'
SELECT 'county' AS t, count(*) FILTER (WHERE NOT ST_IsValid(geom)) AS invalid FROM public.county_boundary
UNION ALL SELECT 'city', count(*) FILTER (WHERE NOT ST_IsValid(geom)) FROM public.city_boundary
UNION ALL SELECT 'province', count(*) FILTER (WHERE NOT ST_IsValid(geom)) FROM public.province_boundary;
`

await writeFile(OUT, sql, 'utf8')
console.log(`features: ${gj.features.length}`)
console.log(`sql size: ${(sql.length / 1024).toFixed(1)} KB`)
console.log(`output  : ${OUT}`)

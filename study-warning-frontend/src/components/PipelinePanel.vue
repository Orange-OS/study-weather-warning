<script setup>
defineProps({
  meta: { type: Object, required: true },
  live: { type: Boolean, default: false },
  /** 启用的采集点位数，用于「成功 · N/N」展示（不跟着点位显隐变） */
  stationCount: { type: Number, default: 0 }
})
</script>

<template>
  <div class="panel">
    <div class="ph">
      <span class="bar"></span>
      <h3>数据链路</h3>
      <span class="sub">PIPELINE</span>
      <span class="tail">{{ live ? '实时' : '快照' }}</span>
    </div>
    <div class="link">
      <div class="lrow2">
        <span class="k">实况任务</span>
        <el-tag class="st-tag ok" size="small" effect="plain" round>
          {{ meta.lastCurrentRun }} 成功 · {{ stationCount }}/{{ stationCount }}
        </el-tag>
      </div>
      <div class="lrow2">
        <span class="k">预报任务</span>
        <el-tag class="st-tag ok" size="small" effect="plain" round>
          {{ meta.lastForecastRun }} 成功 · {{ meta.dailyRows }} 行
        </el-tag>
      </div>
      <div class="lrow2">
        <span class="k">连续失败</span>
        <el-tag class="st-tag" size="small" effect="plain" round>{{ meta.failCount }} 次</el-tag>
      </div>
      <div class="lrow2">
        <span class="k">数据库</span>
        <span class="v">{{ meta.database }} · {{ meta.slots }} 档</span>
      </div>
      <div class="steps">
        <div class="step"><div class="v num">{{ meta.currentRows }}</div><div class="k">实况记录</div></div>
        <div class="step"><div class="v num">{{ meta.dailyRows }}</div><div class="k">预报记录</div></div>
        <div class="step"><div class="v num">{{ meta.slots }}</div><div class="k">时间档位</div></div>
      </div>
      <div class="src">
        数据源 {{ meta.source }} /v1/forecast · 点位来自 weather_location<br />
        写入表 weather_current · weather_daily · 幂等 upsert · 字体 MiSans
      </div>
    </div>
  </div>
</template>

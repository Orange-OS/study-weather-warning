package com.example.weatherwarning.service;

import com.example.weatherwarning.client.EcmwfGridClient;
import com.example.weatherwarning.config.GridProperties;
import com.example.weatherwarning.entity.GridSource;
import com.example.weatherwarning.entity.WeatherGridFile;
import com.example.weatherwarning.mapper.GridSourceMapper;
import com.example.weatherwarning.mapper.WeatherGridFileMapper;
import com.example.weatherwarning.model.GridSyncResult;
import com.example.weatherwarning.model.MergeOutcome;
import com.example.weatherwarning.util.GridTimes;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 网格下载的补漏规划：重点是「最新起报已就绪时，仍要回去补更早漏采的起报」。
 */
@ExtendWith(MockitoExtension.class)
class GridDownloadServiceTest {

    /** 固定在一个 00z 之后、12z 已发布的 UTC 时刻，便于精确推断候选顺序 */
    private static final LocalDateTime NOW_UTC = LocalDateTime.of(2026, 12, 19, 16, 0);

    @TempDir
    Path tempDir;

    @Mock
    private GridSourceMapper sourceMapper;

    @Mock
    private WeatherGridFileMapper gridFileMapper;

    @Mock
    private EcmwfGridClient client;

    @Mock
    private GribMerger merger;

    private GridDownloadService service;
    private GridSource source;
    private Path readyFile;

    @BeforeEach
    void setUp() throws Exception {
        GridProperties properties = new GridProperties();
        properties.setMaxInitsPerRound(2);
        service = new GridDownloadService(properties, sourceMapper, gridFileMapper, client, merger);

        source = new GridSource();
        source.setId(1L);
        source.setSourceCode("ECMWF_IFS_OPER_0P25");
        source.setSourceName("ECMWF IFS 确定性 0.25°");
        source.setResolution("0p25");
        source.setStream("oper");
        source.setDataType("fc");
        source.setInitHours("0,6,12,18");
        source.setStepsSpec("*:0-144/3,150-360/6");
        source.setParamCodes("2t,tp");
        source.setLookbackHours(48);
        source.setRetentionDays(0);

        readyFile = tempDir.resolve("ready.grib2");
        Files.write(readyFile, "fixture".getBytes(StandardCharsets.UTF_8));

        // 探活 URL 里带上起报时间与末时效，下面的 exists() 按起报时间区分是否已发布完整
        when(client.stepFileUrl(any(GridSource.class), any(LocalDateTime.class), anyInt(), anyString(), eq(true)))
                .thenAnswer(invocation -> invocation.getArgument(1) + "|" + invocation.getArgument(2));
    }

    @Test
    void backfillsOlderInitWhenNewerInitsAreReady() {
        LocalDateTime missing = LocalDateTime.of(2026, 12, 19, 0, 0);
        when(gridFileMapper.selectBySourceAndInit(eq(1L), any(LocalDateTime.class))).thenAnswer(invocation -> {
            LocalDateTime initUtc = GridTimes.toUtc(invocation.getArgument(1));
            return initUtc.equals(missing) ? null : readyRow(initUtc);
        });
        when(client.exists(anyString())).thenReturn(true);

        List<LocalDateTime> pending = service.planInits(source, NOW_UTC, "2t,tp").pending;

        assertEquals(Collections.singletonList(missing), pending);
    }

    @Test
    void plansAtMostConfiguredInitsPerRoundNewestFirst() {
        when(gridFileMapper.selectBySourceAndInit(eq(1L), any(LocalDateTime.class))).thenReturn(null);
        when(client.exists(anyString())).thenReturn(true);

        List<LocalDateTime> pending = service.planInits(source, NOW_UTC, "2t,tp").pending;

        assertEquals(2, pending.size());
        assertEquals(LocalDateTime.of(2026, 12, 19, 12, 0), pending.get(0));
        assertEquals(LocalDateTime.of(2026, 12, 19, 6, 0), pending.get(1));
    }

    @Test
    void skipsIncompleteNewestAndBackfillsOlderComplete() {
        LocalDateTime notPublished = LocalDateTime.of(2026, 12, 19, 12, 0);
        when(gridFileMapper.selectBySourceAndInit(eq(1L), any(LocalDateTime.class))).thenReturn(null);
        when(client.exists(anyString())).thenAnswer(invocation -> {
            String url = invocation.getArgument(0);
            return !url.startsWith(notPublished.toString());
        });

        List<LocalDateTime> pending = service.planInits(source, NOW_UTC, "2t,tp").pending;

        assertEquals(Arrays.asList(
                LocalDateTime.of(2026, 12, 19, 6, 0),
                LocalDateTime.of(2026, 12, 19, 0, 0)
        ), pending);
    }

    @Test
    void syncDownloadsOlderMissingInitEvenWhenNewestAreReady() throws Exception {
        LocalDateTime missing = LocalDateTime.of(2026, 12, 19, 0, 0);
        when(gridFileMapper.selectBySourceAndInit(eq(1L), any(LocalDateTime.class))).thenAnswer(invocation -> {
            LocalDateTime initUtc = GridTimes.toUtc(invocation.getArgument(1));
            return initUtc.equals(missing) ? null : readyRow(initUtc);
        });
        when(client.exists(anyString())).thenReturn(true);
        MergeOutcome outcome = new MergeOutcome();
        outcome.setFileName("merged.grib2");
        outcome.setFilePath(readyFile.toAbsolutePath().toString());
        outcome.setFileSize(123L);
        outcome.setFieldCount(5);
        outcome.setChecksum("checksum");
        when(merger.merge(eq(source), eq(missing), anyList())).thenReturn(outcome);

        GridDownloadService spied = spy(service);
        doReturn(NOW_UTC).when(spied).nowUtc();

        GridSyncResult result = spied.syncSource(source);

        verify(merger).merge(eq(source), eq(missing), anyList());
        assertTrue(result.isReady());
        assertEquals(123L, result.getBytes());
        assertEquals(5, result.getFieldCount());
        assertTrue(result.getMessage().contains("成功 1"));
    }

    private WeatherGridFile readyRow(LocalDateTime initUtc) {
        WeatherGridFile row = new WeatherGridFile();
        row.setSourceId(1L);
        row.setStatus(WeatherGridFile.STATUS_READY);
        row.setInitTime(GridTimes.toBj(initUtc));
        row.setParamCodes("2t,tp");
        row.setStepSpec("*:0-144/3,150-360/6");
        row.setResolution("0p25");
        row.setStream("oper");
        row.setDataType("fc");
        row.setFilePath(readyFile.toAbsolutePath().toString());
        return row;
    }
}

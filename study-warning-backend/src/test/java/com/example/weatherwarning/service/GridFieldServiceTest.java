package com.example.weatherwarning.service;

import com.example.weatherwarning.config.GridProperties;
import com.example.weatherwarning.dto.GridFieldView;
import com.example.weatherwarning.dto.GribFieldResponse;
import com.example.weatherwarning.entity.WeatherGridFile;
import com.example.weatherwarning.mapper.WeatherGridFileMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GridFieldServiceTest {

    private static final String BBOX = "113.025,36.935,115.983,39.263";

    @TempDir
    Path rootDir;

    @Mock
    private WeatherGridFileMapper fileMapper;

    @Mock
    private GridStepService stepService;

    @Mock
    private GridFieldDecoderClient decoderClient;

    private GridFieldService service;
    private WeatherGridFile file;
    private AtomicInteger decodeCalls;

    @BeforeEach
    void setUp() throws Exception {
        Path grib = rootDir.resolve("20261217/00z/oper.grib2");
        Files.createDirectories(grib.getParent());
        Files.write(grib, "fixture".getBytes(StandardCharsets.UTF_8));

        file = new WeatherGridFile();
        file.setId(7L);
        file.setStatus(WeatherGridFile.STATUS_READY);
        file.setSourceCode("ECMWF_IFS_OPER_0P25");
        file.setSourceName("ECMWF IFS 0.25°");
        file.setInitTime(LocalDateTime.of(2026, 12, 17, 8, 0));
        file.setParamCodes("2t,tp,tprate");
        file.setFilePath(grib.toAbsolutePath().normalize().toString());

        GridProperties properties = new GridProperties();
        properties.setRootDir(rootDir.toAbsolutePath().normalize().toString());
        GridParamRegistry registry = new GridParamRegistry();
        decodeCalls = new AtomicInteger();
        when(fileMapper.selectById(7L)).thenReturn(file);
        service = new GridFieldService(fileMapper, properties, stepService, registry, decoderClient);
    }

    private GribFieldResponse response(Double... values) {
        GribFieldResponse raw = new GribFieldResponse();
        raw.setNx(values.length);
        raw.setNy(1);
        raw.setWest(113.0);
        raw.setSouth(37.0);
        raw.setEast(114.0);
        raw.setNorth(39.0);
        raw.setDlon(1.0);
        raw.setDlat(1.0);
        raw.setValues(Arrays.asList(values));
        return raw;
    }

    @Test
    void convertsTemperatureAndCachesClippedField() {
        when(stepService.allows(file, 24)).thenReturn(true);
        when(decoderClient.decode(anyString(), any(), anyInt(), any())).thenAnswer(invocation -> {
            decodeCalls.incrementAndGet();
            return response(273.15, null);
        });

        GridFieldView view = service.field(7L, "2t", 24, BBOX);

        assertEquals(7L, view.getFileId());
        assertEquals("2t", view.getParam());
        assertEquals("℃", view.getUnit());
        assertEquals(24, view.getStep());
        assertEquals(LocalDateTime.of(2026, 12, 18, 8, 0), view.getValidTime());
        assertEquals(0.0, view.getValues().get(0));
        assertNull(view.getValues().get(1));
        assertEquals(1, view.getValidCount());
        assertEquals(0.0, view.getMin());
        assertEquals(1, decodeCalls.get());

        service.field(7L, "2t", 24, BBOX);
        assertEquals(1, decodeCalls.get(), "相同查询应命中后端缓存");
    }

    @Test
    void convertsPrecipitationFromMetresToMillimetres() {
        when(stepService.allows(file, 48)).thenReturn(true);
        when(decoderClient.decode(anyString(), any(), anyInt(), any())).thenReturn(response(0.001, 0.0));

        GridFieldView view = service.field(7L, "tp", 48, BBOX);

        assertEquals(1.0, view.getValues().get(0));
        assertEquals(0.0, view.getValues().get(1));
        assertEquals("mm", view.getUnit());
    }

    @Test
    void rejectsUnsupportedParamAndDisallowedStep() {
        ResponseStatusException paramError = assertThrows(ResponseStatusException.class,
                () -> service.field(7L, "ptype", 24, BBOX));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, paramError.getStatus());

        when(stepService.allows(file, 99)).thenReturn(false);
        ResponseStatusException stepError = assertThrows(ResponseStatusException.class,
                () -> service.field(7L, "2t", 99, BBOX));
        assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, stepError.getStatus());
    }

    @Test
    void rejectsFileOutsideGridRoot() throws Exception {
        Path outside = Files.createTempFile("grid-outside", ".grib2");
        Files.write(outside, "x".getBytes(StandardCharsets.UTF_8));
        try {
            file.setFilePath(outside.toAbsolutePath().normalize().toString());
            ResponseStatusException error = assertThrows(ResponseStatusException.class,
                    () -> service.field(7L, "2t", 24, BBOX));
            assertEquals(HttpStatus.UNPROCESSABLE_ENTITY, error.getStatus());
        } finally {
            Files.deleteIfExists(outside);
        }
    }
}

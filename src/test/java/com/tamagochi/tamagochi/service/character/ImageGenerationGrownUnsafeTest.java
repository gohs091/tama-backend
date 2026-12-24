package com.tamagochi.tamagochi.service.character;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Base64;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ImageGenerationGrownUnsafeTest {
    private static final byte[] PNG = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==");

    private final DoodleSubjectService subjects = mock(DoodleSubjectService.class);
    private final SketchDesignService sketchDesign = mock(SketchDesignService.class);
    private final FinalDesignService finalDesign = mock(FinalDesignService.class);
    private ImageGenerationService images;

    @BeforeEach
    void setUp() {
        images = new ImageGenerationService(new ObjectMapper());
        ReflectionTestUtils.setField(images, "doodleSubjectService", subjects);
        ReflectionTestUtils.setField(images, "sketchDesignService", sketchDesign);
        ReflectionTestUtils.setField(images, "finalDesignService", finalDesign);
        when(subjects.describe(any(), anyString())).thenThrow(new PhotoRejectedException("unsafe"));
        when(subjects.describe(any(), anyString(), anyString())).thenThrow(new PhotoRejectedException("unsafe"));
    }

    @Test
    @DisplayName("결제 전 읽기(ownRead)는 전처럼 거절을 올린다")
    void readStillRejects() {
        assertThatThrownBy(() -> images.ownRead(PNG, "image/png")).isInstanceOf(PhotoRejectedException.class);
    }

    @Test
    @DisplayName("스케치(ownChild): 거절을 삼키고 정체 없이 디자인으로 넘어간다 (이름 힌트가 있어도)")
    void childSwallows() {
        ArgumentCaptor<SketchDesignService.Source> source = ArgumentCaptor.forClass(SketchDesignService.Source.class);
        when(sketchDesign.designOne(source.capture())).thenThrow(new IllegalStateException("디자인까지 왔다"));

        assertThatThrownBy(() -> images.ownChild(PNG, "image/png", PNG, "fire", null))
                .isInstanceOf(IllegalStateException.class).hasMessage("디자인까지 왔다");
        assertThat(source.getValue().origin()).isNull();

        assertThatThrownBy(() -> images.withOwnHint("거북이", () -> images.ownChild(PNG, "image/png", PNG, "fire", "붉은 잉크")))
                .isInstanceOf(IllegalStateException.class).hasMessage("디자인까지 왔다");
        assertThat(source.getValue().origin()).isNull();
    }

    @Test
    @DisplayName("완성작(ownAdult): 거절을 삼키고 정체(subject) 없이 디자인으로 넘어간다")
    void adultSwallows() {
        when(finalDesign.designOne(any(), any(), anyString(), isNull(), any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> images.ownAdult(PNG, "image/png", PNG, null))
                .isInstanceOf(IllegalStateException.class).hasMessage("완성작 디자인 실패");
        verify(finalDesign).designOne(eq(PNG), eq(PNG), eq("image/png"), isNull(), isNull());
    }

    @Test
    @DisplayName("저장해 둔 정체가 없을 때 다시 읽기(originFor): 거절을 삼키고 null (예전 그리기 길의 진화)")
    void originSwallows() {
        Object origin = ReflectionTestUtils.invokeMethod(images, "originFor", "toss_7", PNG, "image/png");
        assertThat(origin).isNull();
    }
}

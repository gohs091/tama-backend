package com.tamagochi.tamagochi.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.List;

/**
 * 서버가 켜질 때 한 번 (MySQL만): 알 밑그림 표(egg_sketch)의 그림 칸을 LONGTEXT 로 넓힌다. 여러 번 돌아도 안전하다.
 * 2026-12-16 주인(아이폰): 사진으로 만든 알이 깨어나지 않았다. 원인: 두 칸이 @Lob 에 길이 없이 만들어져 MySQL 에서 tinytext(255바이트)였다
 * (H2 는 clob 이라 테스트에서는 안 보였다). 그림은 수십 ~ 수백 KB 라 12/11부터 알 맡기기(PUT /egg)가 모두 "Data too long" 으로 실패했고,
 * 서버에 알이 없으니 깨우기(hatch)는 NO_EGG 였다.
 * ddl-auto: update 는 이미 있는 칸의 종류를 바꾸지 않아서 여기서 직접 바꾼다. 실패해도 서버는 뜨고 로그만 남긴다.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class EggSketchColumnMigration implements ApplicationRunner {

    static final List<String> COLUMNS = List.of("sketch", "show_image");

    private final JdbcTemplate jdbc;
    private final DataSource dataSource;

    @Override
    public void run(ApplicationArguments args) {
        try (Connection c = dataSource.getConnection()) {
            if (!c.getMetaData().getDatabaseProductName().toLowerCase().contains("mysql")) return;
        } catch (Exception e) {
            log.warn("DB 종류를 확인하지 못해 알 밑그림 칸 넓히기를 건너뜀: {}", e.getMessage());
            return;
        }
        for (String column : COLUMNS) {
            try {
                List<String> types = jdbc.queryForList(
                        "SELECT DATA_TYPE FROM information_schema.COLUMNS " +
                        "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'egg_sketch' AND COLUMN_NAME = ?", String.class, column);
                if (types.isEmpty() || "longtext".equalsIgnoreCase(types.get(0))) continue;
                jdbc.execute("ALTER TABLE egg_sketch MODIFY `" + column + "` LONGTEXT NOT NULL");
                log.info("egg_sketch.{} 칸을 {} → longtext 로 넓힘", column, types.get(0));
            } catch (Exception e) {
                log.error("egg_sketch.{} 칸을 넓히지 못함 (알 맡기기가 계속 실패한다): {}", column, e.getMessage());
            }
        }
    }
}

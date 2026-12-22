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

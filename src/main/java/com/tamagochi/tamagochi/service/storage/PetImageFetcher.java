package com.tamagochi.tamagochi.service.storage;

import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * S3 키의 그림을 CDN 주소로 받는다 (PetThumbs · 원본 그림 주기와 같은 길: 서버 역할에 S3 읽기 권한을 따로 두지 않는다).
 * 키에 내용 해시가 들어 있어 같은 키는 늘 같은 그림이다. 받지 못하면 null
 */
@Component
public class PetImageFetcher {

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    public byte[] fetch(String key) {
        String url = PetImageUrls.of(key);
        if (url == null) return null;
        try {
            HttpResponse<byte[]> res = HTTP.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(8)).build(),
                    HttpResponse.BodyHandlers.ofByteArray());
            return res.statusCode() == 200 ? res.body() : null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            return null;
        }
    }
}

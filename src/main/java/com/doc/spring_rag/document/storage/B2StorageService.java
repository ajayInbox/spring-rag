package com.doc.spring_rag.document.storage;

import com.doc.spring_rag.common.LogUtils;
import com.doc.spring_rag.config.StorageProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.*;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.GetObjectPresignRequest;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;

@Service
@RequiredArgsConstructor
@Slf4j
public class B2StorageService implements StorageService{

    private final S3Client  s3Client;
    private final S3Presigner s3Presigner;
    private final StorageProperties storageProperties;

    @Override
    public void put(String key, InputStream data, long contentLength, String contentType) {
        long startNanos = System.nanoTime();
        byte[] bytes;
        try {
            bytes = data.readAllBytes();
        } catch (IOException e) {
            log.error("Failed reading input stream for storage put bucket={} key={}",
                    storageProperties.bucket(), key, e);
            throw new RuntimeException(e);
        }

        s3Client.putObject(
                PutObjectRequest.builder()
                        .bucket(storageProperties.bucket())
                        .key(key)
                        .contentType(contentType)
                        .contentLength(contentLength)
                        .build(),
                RequestBody.fromBytes(bytes)
        );
        log.debug("Stored object in S3 bucket={} key={} bytes={} contentType={} durationMs={}",
                storageProperties.bucket(), key, bytes.length, contentType, LogUtils.elapsedMs(startNanos));
    }

    @Override
    public InputStream get(String key) {
        log.debug("Fetching object stream from S3 bucket={} key={}", storageProperties.bucket(), key);
        return s3Client.getObject(
                GetObjectRequest.builder()
                        .bucket(storageProperties.bucket())
                        .key(key)
                        .build()
        );
    }

    @Override
    public String getAsString(String key) {
        long startNanos = System.nanoTime();
        try(InputStream intStream = get(key)) {
            ByteArrayOutputStream outStream = new ByteArrayOutputStream();
            intStream.transferTo(outStream);
            String result = outStream.toString(StandardCharsets.UTF_8);
            log.debug("Read object as string bucket={} key={} chars={} durationMs={}",
                    storageProperties.bucket(), key, result.length(), LogUtils.elapsedMs(startNanos));
            return result;
        } catch (IOException e) {
            log.error("Failed reading object as string bucket={} key={}", storageProperties.bucket(), key, e);
            throw new RuntimeException(e);
        }
    }

    @Override
    public PreSignedUrl presignUrl(String key, Duration duration) {
        PresignedGetObjectRequest presignedGetObjectRequest = s3Presigner.presignGetObject(
                GetObjectPresignRequest.builder()
                        .signatureDuration(duration)
                        .getObjectRequest(
                                GetObjectRequest.builder()
                                        .bucket(storageProperties.bucket())
                                        .key(key)
                                        .build()
                        )
                        .build()
        );
        log.debug("Generated pre-signed GET URL bucket={} key={} ttlSeconds={}",
                storageProperties.bucket(), key, duration.toSeconds());
        return new PreSignedUrl(presignedGetObjectRequest.url().toString(),
                Instant.now().plus(duration));
    }

    @Override
    public void delete(String key) {
        long startNanos = System.nanoTime();
        s3Client.deleteObject(
                DeleteObjectRequest.builder()
                        .bucket(storageProperties.bucket())
                        .key(key)
                        .build()
        );
        log.info("Deleted object from S3 bucket={} key={} durationMs={}",
                storageProperties.bucket(), key, LogUtils.elapsedMs(startNanos));
    }

    @Override
    public boolean exists(String key) {
        try {
            s3Client.headObject(
                    HeadObjectRequest.builder()
                            .bucket(storageProperties.bucket())
                            .key(key)
                            .build()
            );
            log.debug("S3 object exists bucket={} key={} exists=true", storageProperties.bucket(), key);
            return true;
        }catch (NoSuchKeyException ex){
            log.debug("S3 object exists bucket={} key={} exists=false", storageProperties.bucket(), key);
            return false;
        }
    }
}

package com.doc.spring_rag.document.storage;

import com.doc.spring_rag.config.StorageProperties;
import lombok.RequiredArgsConstructor;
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
public class B2StorageService implements StorageService{

    private final S3Client  s3Client;
    private final S3Presigner s3Presigner;
    private final StorageProperties storageProperties;

    @Override
    public void put(String key, InputStream data, long contentLength, String contentType) {

        byte[] bytes;
        try {
            bytes = data.readAllBytes();
        } catch (IOException e) {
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
    }

    @Override
    public InputStream get(String key) {
        return s3Client.getObject(
                GetObjectRequest.builder()
                        .bucket(storageProperties.bucket())
                        .key(key)
                        .build()
        );
    }

    @Override
    public String getAsString(String key) {
        try(InputStream intStream = get(key)) {
            ByteArrayOutputStream outStream = new ByteArrayOutputStream();
            intStream.transferTo(outStream);
            return outStream.toString(StandardCharsets.UTF_8);
        } catch (IOException e) {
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
        return new PreSignedUrl(presignedGetObjectRequest.url().toString(),
                Instant.now().plus(duration));
    }

    @Override
    public void delete(String key) {
        s3Client.deleteObject(
                DeleteObjectRequest.builder()
                        .bucket(storageProperties.bucket())
                        .key(key)
                        .build()
        );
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
            return true;
        }catch (NoSuchKeyException ex){
            return false;
        }
    }
}

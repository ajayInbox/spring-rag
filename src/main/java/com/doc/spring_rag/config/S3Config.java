package com.doc.spring_rag.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.S3Configuration;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;

import java.net.URI;

@Configuration
@RequiredArgsConstructor
@Slf4j
public class S3Config {

    private final StorageProperties storageProperties;

    @Bean
    public S3Client s3Client() {
        URI endpoint = endpointUri();
        log.info("Initializing S3Client endpoint={} region={} bucket={} pathStyleAccess={}",
                endpoint, storageProperties.region(), storageProperties.bucket(), storageProperties.pathStyleAccess());
        return S3Client.builder()
                .endpointOverride(endpoint)
                .region(Region.of(storageProperties.region()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(
                                storageProperties.keyId(),
                                storageProperties.applicationKey()
                        )
                ))
                .serviceConfiguration(
                        S3Configuration.builder()
                                .pathStyleAccessEnabled(storageProperties.pathStyleAccess())
                                .chunkedEncodingEnabled(false)
                                .build()
                )
                .build();
    }

    @Bean
    public S3Presigner s3Presigner() {
        URI endpoint = endpointUri();
        log.info("Initializing S3Presigner endpoint={} region={} pathStyleAccess={}",
                endpoint, storageProperties.region(), storageProperties.pathStyleAccess());
        return S3Presigner.builder()
                .endpointOverride(endpoint)
                .region(Region.of(storageProperties.region()))
                .credentialsProvider(StaticCredentialsProvider.create(
                        AwsBasicCredentials.create(
                                storageProperties.keyId(),
                                storageProperties.applicationKey()
                        )
                ))
                .serviceConfiguration(
                        S3Configuration.builder()
                                .pathStyleAccessEnabled(storageProperties.pathStyleAccess())
                                .build()
                )
                .build();
    }

    private URI endpointUri() {
        String endpoint = storageProperties.endpoint();
        if (endpoint == null || endpoint.isBlank()) {
            throw new IllegalStateException("app.storage.endpoint (STORAGE_ENDPOINT) must be configured");
        }
        String normalized = endpoint.contains("://") ? endpoint : "https://" + endpoint;
        return URI.create(normalized);
    }
}

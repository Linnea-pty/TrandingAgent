package com.linnea.tradingagent.service;

import org.springframework.web.multipart.MultipartFile;

import com.linnea.tradingagent.dto.StoredImage;

public interface FileStorageService {

    StoredImage store(MultipartFile file, String scene);

    void delete(String objectKey);

    boolean exists(String objectKey);

    String urlFor(String objectKey);
}

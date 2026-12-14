package com.linnea.tradingagent.controller;

import java.util.List;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.linnea.tradingagent.common.ApiResponse;
import com.linnea.tradingagent.common.BizException;
import com.linnea.tradingagent.dto.StoredImage;
import com.linnea.tradingagent.service.FileStorageService;

@RestController
@RequestMapping("/api/files")
public class FileController {

    private final FileStorageService fileStorageService;

    public FileController(FileStorageService fileStorageService) {
        this.fileStorageService = fileStorageService;
    }

    @PostMapping("/images")
    public ApiResponse<StoredImage> upload(@RequestParam("file") MultipartFile file,
                                           @RequestParam(defaultValue = "product") String scene) {
        if (!List.of("product", "avatar").contains(scene)) {
            throw BizException.badRequest("不支持的图片场景");
        }
        return ApiResponse.ok(fileStorageService.store(file, scene));
    }
}

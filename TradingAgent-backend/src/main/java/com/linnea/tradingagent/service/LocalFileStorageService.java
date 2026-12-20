package com.linnea.tradingagent.service;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.linnea.tradingagent.common.BizException;
import com.linnea.tradingagent.config.AppProperties;
import com.linnea.tradingagent.dto.StoredImage;
import com.linnea.tradingagent.dto.StoredVideo;

@Service
public class LocalFileStorageService implements FileStorageService {

    private static final Logger log = LoggerFactory.getLogger(LocalFileStorageService.class);
    private static final DateTimeFormatter DATE_DIR = DateTimeFormatter.ofPattern("yyyy/MM");
    private static final long MAX_PIXELS = 40_000_000L;

    private static final List<String> VIDEO_EXTENSIONS = List.of("mp4", "webm", "mov", "m4v");

    private final Path root;
    private final String publicPrefix;
    private final long maxBytes;
    private final long videoMaxBytes;
    private final int maxDimension;

    public LocalFileStorageService(AppProperties properties) {
        AppProperties.Storage storage = properties.getStorage();
        this.root = Paths.get(storage.getRoot()).toAbsolutePath().normalize();
        this.publicPrefix = trimTrailingSlash(storage.getPublicPrefix());
        this.maxBytes = Math.max(1, storage.getMaxSizeMb()) * 1024L * 1024L;
        this.videoMaxBytes = Math.max(1, storage.getVideoMaxSizeMb()) * 1024L * 1024L;
        this.maxDimension = Math.max(320, storage.getMaxDimension());
        try {
            Files.createDirectories(root);
        } catch (IOException ex) {
            throw new IllegalStateException("无法创建图片存储目录: " + root, ex);
        }
    }

    @Override
    public StoredImage store(MultipartFile file, String scene) {
        if (file == null || file.isEmpty()) {
            throw BizException.badRequest("请选择要上传的图片");
        }
        if (file.getSize() > maxBytes) {
            throw BizException.badRequest("图片不能超过 " + (maxBytes / 1024 / 1024) + "MB");
        }
        boolean avatar = "avatar".equals(scene);
        BufferedImage source = readImage(file);
        BufferedImage main = avatar ? square(source, 512) : resize(source, maxDimension);
        BufferedImage thumb = avatar ? main : resize(source, 480);

        String dateDir = LocalDate.now().format(DATE_DIR);
        String fileName = UUID.randomUUID().toString().replace("-", "");
        String objectKey = scene + "/" + dateDir + "/" + fileName + ".jpg";
        Path mainPath = resolve(objectKey);

        try {
            Files.createDirectories(mainPath.getParent());
            writeJpeg(main, mainPath);
            String thumbKey = objectKey;
            if (!avatar) {
                thumbKey = objectKey.replace(".jpg", "_thumb.jpg");
                writeJpeg(thumb, resolve(thumbKey));
            }
            log.info("图片已保存: {} ({}x{})", objectKey, main.getWidth(), main.getHeight());
            return new StoredImage(urlFor(objectKey), urlFor(thumbKey), objectKey, thumbKey,
                    main.getWidth(), main.getHeight());
        } catch (IOException ex) {
            delete(objectKey);
            throw new IllegalStateException("图片保存失败", ex);
        }
    }

    @Override
    public StoredVideo storeVideo(MultipartFile file, String scene) {
        if (file == null || file.isEmpty()) {
            throw BizException.badRequest("请选择要上传的视频");
        }
        if (file.getSize() > videoMaxBytes) {
            throw BizException.badRequest("视频不能超过 " + (videoMaxBytes / 1024 / 1024) + "MB");
        }
        String original = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        int dot = original.lastIndexOf('.');
        String ext = dot >= 0 ? original.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
        if (!VIDEO_EXTENSIONS.contains(ext)) {
            throw BizException.badRequest("仅支持 MP4、WebM、MOV 视频格式");
        }
        String contentType = file.getContentType();
        if (contentType != null && !contentType.isBlank()
                && !contentType.startsWith("video/") && !contentType.equals("application/octet-stream")) {
            throw BizException.badRequest("视频文件类型不正确");
        }
        String dateDir = LocalDate.now().format(DATE_DIR);
        String fileName = UUID.randomUUID().toString().replace("-", "");
        String objectKey = scene + "/video/" + dateDir + "/" + fileName + "." + ext;
        Path target = resolve(objectKey);
        try {
            Files.createDirectories(target.getParent());
            try (InputStream input = file.getInputStream()) {
                Files.copy(input, target);
            }
            if (Files.size(target) == 0) {
                Files.deleteIfExists(target);
                throw BizException.badRequest("视频文件为空");
            }
            log.info("视频已保存: {} ({} bytes)", objectKey, file.getSize());
            return new StoredVideo(urlFor(objectKey), objectKey, contentType, file.getSize());
        } catch (IOException ex) {
            throw new IllegalStateException("视频保存失败", ex);
        }
    }

    @Override
    public void delete(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            return;
        }
        try {
            Path target = resolve(objectKey);
            Files.deleteIfExists(target);
            if (objectKey.endsWith(".jpg")) {
                Files.deleteIfExists(resolve(objectKey.replace(".jpg", "_thumb.jpg")));
            }
        } catch (IOException ex) {
            log.warn("删除图片失败: {}", objectKey, ex);
        }
    }

    @Override
    public boolean exists(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            return false;
        }
        try {
            Path target = resolve(objectKey);
            return Files.isRegularFile(target) && Files.size(target) > 0;
        } catch (IOException ex) {
            return false;
        }
    }

    @Override
    public String urlFor(String objectKey) {
        return publicPrefix + "/" + objectKey.replace("\\", "/");
    }

    private Path resolve(String objectKey) {
        Path target = root.resolve(objectKey).normalize();
        if (!target.startsWith(root)) {
            throw BizException.badRequest("非法的文件路径");
        }
        return target;
    }

    private BufferedImage readImage(MultipartFile file) {
        try (InputStream input = file.getInputStream();
             ImageInputStream imageInput = ImageIO.createImageInputStream(input)) {
            if (imageInput == null) {
                throw BizException.badRequest("无法读取图片，请更换文件");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(imageInput);
            if (!readers.hasNext()) {
                throw BizException.badRequest("仅支持 JPG、PNG 等常见图片格式");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(imageInput, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0) {
                    throw BizException.badRequest("图片尺寸异常");
                }
                if ((long) width * height > MAX_PIXELS) {
                    throw BizException.badRequest("图片像素过大，请压缩后再上传");
                }
                BufferedImage image = reader.read(0);
                if (image == null) {
                    throw BizException.badRequest("图片解析失败，请更换文件");
                }
                return image;
            } finally {
                reader.dispose();
            }
        } catch (IOException ex) {
            throw BizException.badRequest("图片读取失败，请更换文件");
        }
    }

    private BufferedImage resize(BufferedImage source, int maxEdge) {
        int width = source.getWidth();
        int height = source.getHeight();
        int longest = Math.max(width, height);
        if (longest <= maxEdge) {
            return toRgb(source);
        }
        double ratio = (double) maxEdge / longest;
        int targetWidth = Math.max(1, (int) Math.round(width * ratio));
        int targetHeight = Math.max(1, (int) Math.round(height * ratio));
        BufferedImage target = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, targetWidth, targetHeight);
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        graphics.drawImage(source, 0, 0, targetWidth, targetHeight, null);
        graphics.dispose();
        return target;
    }

    private BufferedImage square(BufferedImage source, int edge) {
        int size = Math.min(source.getWidth(), source.getHeight());
        int x = (source.getWidth() - size) / 2;
        int y = (source.getHeight() - size) / 2;
        BufferedImage target = new BufferedImage(edge, edge, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, edge, edge);
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        graphics.drawImage(source, 0, 0, edge, edge, x, y, x + size, y + size, null);
        graphics.dispose();
        return target;
    }

    private BufferedImage toRgb(BufferedImage source) {
        if (source.getType() == BufferedImage.TYPE_INT_RGB) {
            return source;
        }
        BufferedImage target = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, 0, source.getWidth(), source.getHeight());
        graphics.drawImage(source, 0, 0, null);
        graphics.dispose();
        return target;
    }

    private void writeJpeg(BufferedImage image, Path path) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ImageWriteParam param = writer.getDefaultWriteParam();
        param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        param.setCompressionQuality(0.85f);
        try (ImageOutputStream output = ImageIO.createImageOutputStream(path.toFile())) {
            writer.setOutput(output);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
    }

    private String trimTrailingSlash(String value) {
        String prefix = value == null || value.isBlank() ? "/uploads" : value.trim();
        while (prefix.endsWith("/")) {
            prefix = prefix.substring(0, prefix.length() - 1);
        }
        return prefix.isEmpty() ? "/uploads" : prefix;
    }
}

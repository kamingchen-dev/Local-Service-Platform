package com.localservice.controller;

import com.localservice.dto.Result;
import com.localservice.utils.SystemConstants;
import com.localservice.utils.UserHolder;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.InputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Iterator;
import java.util.Locale;
import java.util.UUID;

@RestController
@RequestMapping("/upload")
public class UploadController {
    private final Path directory = Paths.get(SystemConstants.IMAGE_UPLOAD_DIR, "blogs")
            .toAbsolutePath().normalize();

    @PostMapping("/blog")
    public Result uploadImage(@RequestParam("file") MultipartFile image) throws IOException {
        if (image.isEmpty() || image.getSize() > 5L * 1024 * 1024) {
            return Result.fail("Choose a JPEG or PNG image up to 5 MB.");
        }
        try (InputStream input = image.getInputStream(); ImageInputStream stream = ImageIO.createImageInputStream(input)) {
            if (stream == null) {
                return Result.fail("Choose a valid JPEG or PNG image.");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                return Result.fail("Choose a valid JPEG or PNG image.");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(stream);
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!format.equals("jpeg") && !format.equals("png")) {
                    return Result.fail("Choose a JPEG or PNG image.");
                }
                if ((long) reader.getWidth(0) * reader.getHeight(0) > 12_000_000) {
                    return Result.fail("Choose an image smaller than 12 megapixels.");
                }
                String filename = UserHolder.getUser().getId() + "-" + UUID.randomUUID() + "." + format;
                Files.createDirectories(directory);
                if (!ImageIO.write(reader.read(0), format, directory.resolve(filename).toFile())) {
                    throw new IOException("Image could not be encoded");
                }
                return Result.ok("/uploads/blogs/" + filename);
            } finally {
                reader.dispose();
            }
        }
    }

    @RequestMapping(value = {"/blog", "/blog/delete"}, method = RequestMethod.DELETE)
    public Result deleteBlogImg(@RequestParam("name") String name) throws IOException {
        String prefix = "/uploads/blogs/" + UserHolder.getUser().getId() + "-";
        if (!name.startsWith(prefix) || !name.substring(prefix.length()).matches("[a-f0-9-]{36}\\.(jpeg|png)")) {
            return Result.fail("Image not found.");
        }
        Files.deleteIfExists(directory.resolve(name.substring("/uploads/blogs/".length())));
        return Result.ok();
    }
}

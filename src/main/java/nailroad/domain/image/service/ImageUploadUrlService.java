package nailroad.domain.image.service;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Tuple;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import nailroad.domain.image.code.ImageErrorCode;
import nailroad.domain.image.dto.ImageUploadUrlRequest.FileMetadata;
import nailroad.domain.image.dto.ImageUploadUrlResponse;
import nailroad.domain.image.dto.ImageUploadUrlResponse.UploadItem;
import nailroad.domain.image.enums.ImagePurpose;
import nailroad.domain.shop.enums.ShopApprovalStatus;
import nailroad.global.code.GlobalErrorCode;
import nailroad.global.exception.CustomException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.presigner.S3Presigner;
import software.amazon.awssdk.services.s3.presigner.model.PutObjectPresignRequest;

@Service
public class ImageUploadUrlService {

    private static final int EXPIRES_IN_SECONDS = 300;
    private static final long MAX_FILE_SIZE_BYTES = 5 * 1024 * 1024;
    private static final Map<String, String> IMAGE_EXTENSIONS = Map.of(
            "image/jpeg", "jpg",
            "image/png", "png",
            "image/webp", "webp",
            "image/heic", "heic",
            "image/heif", "heif"
    );

    private final S3Presigner presigner;
    private final String bucket;
    private final EntityManager entityManager;

    public ImageUploadUrlService(
            S3Presigner presigner, @Value("${app.s3.bucket}") String bucket, EntityManager entityManager
    ) {
        this.presigner = presigner;
        this.bucket = bucket;
        this.entityManager = entityManager;
    }

    public ImageUploadUrlResponse issue(ImagePurpose purpose, List<FileMetadata> files) {
        if (purpose == ImagePurpose.SHOP || purpose == ImagePurpose.DESIGN
                || purpose == ImagePurpose.ESTIMATE || purpose == ImagePurpose.REVIEW) {
            throw new CustomException(GlobalErrorCode.VALIDATION_FAILED);
        }
        return issueWithPrefix(purpose.getKeyPrefix(), files);
    }

    /**
     * 견적 요청 이미지는 요청한 회원의 경로(estimates/{userId}) 아래에 발급한다.
     * 견적 등록 시 키가 이 경로로 시작하는지 확인해 다른 사람이 올린 이미지를 쓰지 못하게 한다.
     */
    public ImageUploadUrlResponse issueForEstimate(Long userId, List<FileMetadata> files) {
        if (userId == null || userId < 1) {
            throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
        }
        return issueWithPrefix(ImagePurpose.ESTIMATE.getKeyPrefix() + "/" + userId, files);
    }

    /**
     * 리뷰 사진은 작성자 경로(reviews/{userId}) 아래에 발급한다.
     * 리뷰 등록 시 키가 이 경로로 시작하는지 확인해 다른 사람이 올린 사진을 쓰지 못하게 한다.
     */
    public ImageUploadUrlResponse issueForReview(Long userId, List<FileMetadata> files) {
        if (userId == null || userId < 1) {
            throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
        }
        return issueWithPrefix(ImagePurpose.REVIEW.getKeyPrefix() + "/" + userId, files);
    }

    public ImageUploadUrlResponse issueForShop(Long userId, Long shopId, List<FileMetadata> files) {
        verifyApprovedShopOwner(userId, shopId);
        return issueWithPrefix(ImagePurpose.SHOP.getKeyPrefix() + "/" + shopId, files);
    }

    /**
     * 디자인 이미지는 샵 경로(designs/{shopId}) 아래에 발급한다.
     * 디자인 등록 시 키가 이 경로로 시작하는지 확인해 다른 샵이 올린 이미지를 쓰지 못하게 한다.
     */
    public ImageUploadUrlResponse issueForDesign(Long userId, Long shopId, List<FileMetadata> files) {
        verifyApprovedShopOwner(userId, shopId);
        return issueWithPrefix(ImagePurpose.DESIGN.getKeyPrefix() + "/" + shopId, files);
    }

    /** 관리자가 샵 대신 올리는 디자인 이미지. 소유자는 확인하지 않고, 승인된 샵인지만 확인한다. */
    public ImageUploadUrlResponse issueForDesignByAdmin(Long shopId, List<FileMetadata> files) {
        verifyApproved(findShop(shopId));
        return issueWithPrefix(ImagePurpose.DESIGN.getKeyPrefix() + "/" + shopId, files);
    }

    private void verifyApprovedShopOwner(Long userId, Long shopId) {
        if (userId == null || userId < 1) {
            throw new CustomException(GlobalErrorCode.UNAUTHORIZED);
        }
        Tuple shop = findShop(shopId);
        if (!userId.equals(shop.get("ownerId", Long.class))) {
            throw new CustomException(GlobalErrorCode.FORBIDDEN);
        }
        verifyApproved(shop);
    }

    private Tuple findShop(Long shopId) {
        if (shopId == null || shopId < 1) {
            throw new CustomException(GlobalErrorCode.VALIDATION_FAILED);
        }

        Tuple shop = entityManager.createQuery("""
                SELECT s.user.id AS ownerId, s.approvalStatus AS approvalStatus
                FROM Shop s WHERE s.id = :shopId AND s.deletedAt IS NULL
                """, Tuple.class)
                .setParameter("shopId", shopId)
                .getSingleResultOrNull();
        if (shop == null) {
            throw new CustomException(GlobalErrorCode.NOT_FOUND);
        }
        return shop;
    }

    private void verifyApproved(Tuple shop) {
        if (shop.get("approvalStatus", ShopApprovalStatus.class) != ShopApprovalStatus.APPROVED) {
            throw new CustomException(GlobalErrorCode.CONFLICT);
        }
    }

    private ImageUploadUrlResponse issueWithPrefix(String prefix, List<FileMetadata> files) {
        List<PutObjectRequest> objectRequests = files.stream()
                .map(file -> prepareUpload(prefix, file))
                .toList();

        List<UploadItem> items = objectRequests.stream().map(this::signUpload).toList();
        return new ImageUploadUrlResponse(items);
    }

    private PutObjectRequest prepareUpload(String prefix, FileMetadata file) {
        long sizeBytes = file.sizeBytes();
        if (sizeBytes <= 0) {
            throw new CustomException(ImageErrorCode.INVALID_FILE_SIZE);
        }
        if (sizeBytes > MAX_FILE_SIZE_BYTES) {
            throw new CustomException(ImageErrorCode.FILE_TOO_LARGE);
        }

        String contentType = file.contentType();
        String extension = contentType == null ? null : IMAGE_EXTENSIONS.get(contentType);
        if (extension == null) {
            throw new CustomException(ImageErrorCode.UNSUPPORTED_CONTENT_TYPE);
        }

        String imageKey = prefix + "/" + UUID.randomUUID() + "." + extension;
        return PutObjectRequest.builder()
                .bucket(bucket)
                .key(imageKey)
                .contentType(contentType)
                // 브라우저가 보내는 실제 Content-Length를 서명의 파일 크기와 일치시킵니다.
                .contentLength(sizeBytes)
                .build();
    }

    private UploadItem signUpload(PutObjectRequest objectRequest) {
        PutObjectPresignRequest presignRequest = PutObjectPresignRequest.builder()
                .signatureDuration(Duration.ofSeconds(EXPIRES_IN_SECONDS))
                .putObjectRequest(objectRequest)
                .build();

        String uploadUrl = presigner.presignPutObject(presignRequest).url().toString();
        return new UploadItem(uploadUrl, objectRequest.key(), EXPIRES_IN_SECONDS);
    }
}

import io.minio.MinioClient;
import io.minio.BucketExistsArgs;

public class TestS3 {
    public static void main(String[] args) throws Exception {
        try {
            MinioClient minioClient = MinioClient.builder()
                .endpoint("http://s3-dimh04yx1tgaoa25d6lt8y8v.66.116.235.77.sslip.io")
                .credentials("DXOWKFWZVJ7BTVK62C4S", "Y3PIYQz9jPoUTKHzX5X+7sTExsN+1KEkNIyRtx4w")
                .build();
            
            boolean found = minioClient.bucketExists(BucketExistsArgs.builder().bucket("ashok-payroll-staging").build());
            System.out.println("Bucket exists: " + found);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}

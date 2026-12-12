package ec.edu.uteq.presus.evaluacion;

import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.BucketAlreadyOwnedByYouException;
import software.amazon.awssdk.services.s3.model.S3Exception;

import java.net.URI;
import java.time.Duration;
import java.util.UUID;

@Component
@Lazy
class MinioActas implements ArchivoActas, DisposableBean {
    private static final String BUCKET = "actas-bccp";
    private final S3Client cliente;

    MinioActas(@Value("${MINIO_URL}") URI url, @Value("${MINIO_USUARIO}") String usuario,
               @Value("${MINIO_CLAVE}") String clave) {
        cliente = S3Client.builder().endpointOverride(url).region(Region.US_EAST_1)
                .forcePathStyle(true)
                .overrideConfiguration(c -> c.apiCallTimeout(Duration.ofSeconds(4)))
                .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(usuario, clave)))
                .build();
    }

    @Override
    public void guardar(UUID id, byte[] pdf) {
        try {
            cliente.headBucket(b -> b.bucket(BUCKET));
        } catch (S3Exception error) {
            if (error.statusCode() != 404) {
                throw error;
            }
            try {
                cliente.createBucket(b -> b.bucket(BUCKET));
            } catch (BucketAlreadyOwnedByYouException creado) {
                // Otra réplica inicializó el mismo bucket.
            }
        }
        cliente.putObject(b -> b.bucket(BUCKET).key(id + ".pdf").contentType("application/pdf"),
                RequestBody.fromBytes(pdf));
    }

    @Override
    public byte[] leer(UUID id) {
        return cliente.getObjectAsBytes(b -> b.bucket(BUCKET).key(id + ".pdf")).asByteArray();
    }

    @Override
    public void eliminar(UUID id) {
        cliente.deleteObject(b -> b.bucket(BUCKET).key(id + ".pdf"));
    }

    @Override
    public void destroy() {
        cliente.close();
    }
}

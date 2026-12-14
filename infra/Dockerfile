FROM mysql:8.4@sha256:32e5836cf9530d670b55a27114f647c7d6bca27efacb87b47f83b41e7362c378 AS mysql-base

FROM mysql-base AS database-amd64
RUN microdnf -y upgrade && microdnf clean all

# Avoid resolving full Oracle Linux repositories under ARM emulation.
# Refresh these pins together with the MySQL digest and repeat the image scan.
FROM scratch AS oracle-fixes
ADD --checksum=sha256:f96be8e272c32a9a53debe32f24764f3ece06607593b47c660c78f02e2cc3d94 https://yum.oracle.com/repo/OracleLinux/OL9/baseos/latest/aarch64/getPackage/openssl-3.5.10-1.0.1.el9_9.aarch64.rpm /openssl.rpm
ADD --checksum=sha256:57f57a06b8b7881bd457e70d8d9e4eca046f1b0c17f2ce790b9c3d1eed4a79cf https://yum.oracle.com/repo/OracleLinux/OL9/baseos/latest/aarch64/getPackage/openssl-libs-3.5.10-1.0.1.el9_9.aarch64.rpm /openssl-libs.rpm
ADD --checksum=sha256:1264f3038d720c506d18882698c84ab567d42741120cce4e7f73154926cf12a0 https://yum.oracle.com/repo/OracleLinux/OL9/baseos/latest/aarch64/getPackage/libzstd-1.5.5-1.el9_9.1.aarch64.rpm /libzstd.rpm
ADD --checksum=sha256:e628a7873b4c70bd95d315ae053f333ccd639fb6fad8ee53886e9adead08a752 https://yum.oracle.com/repo/OracleLinux/OL9/baseos/latest/aarch64/getPackage/zstd-1.5.5-1.el9_9.1.aarch64.rpm /zstd.rpm

FROM mysql-base AS database-arm64
RUN --mount=from=oracle-fixes,target=/patches \
    rpm --import /etc/pki/rpm-gpg/RPM-GPG-KEY-oracle && \
    rpmkeys --checksig /patches/*.rpm && rpm -U /patches/*.rpm

FROM database-${TARGETARCH} AS database

FROM redis:7.4-alpine@sha256:7f7d30b7fdd09467bac58198a1f166dd69789d348d4fe859cccb20e0cf287fbe AS cache
RUN apk upgrade --no-cache

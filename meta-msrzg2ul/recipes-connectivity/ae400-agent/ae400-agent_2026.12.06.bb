SUMMARY = "AE400 phone app connection (relay agent)"
PR = "r2"
DESCRIPTION = "Lets the AE400 phone app reach the unit from anywhere with no port \
forwarding. The agent dials out to the Aspect Labs relay server over HTTPS, keeps \
that connection open and passes the app's requests to the unit's own web server \
on 127.0.0.1:80 (spec 029, applications/cloud-agent)."
HOMEPAGE = "https://www.aspectlabs.com.au/"
LICENSE = "CLOSED"

# The agent is Aspect Labs source kept in the AE400 tree (standard library
# only, no modules to fetch, so the build needs no network). It needs Go 1.24
# or newer, which this Yocto release does not carry, so the build uses the
# same official Go toolchain for the build host as the tailscale recipe,
# pinned by checksum.
GO_HOST_VERSION = "1.27.4"
SRC_URI = "https://dl.google.com/go/go${GO_HOST_VERSION}.linux-amd64.tar.gz;name=gohost"
SRC_URI[gohost.sha256sum] = "7226736c2339719cda28fbf3a54d71aa63bcefe376e98cef00034268dab24840"

AE400_CLOUD_AGENT = "${TOPDIR}/../applications/cloud-agent"
S = "${WORKDIR}"
B = "${WORKDIR}/build"

# Service account: the agent never runs as root. The service script uses
# this account when the image has it and "nobody" on units that were updated
# by bundle from an image without it.
inherit useradd
USERADD_PACKAGES = "${PN}"
GROUPADD_PARAM:${PN} = "--system ae400agent"
USERADD_PARAM:${PN} = "--system --no-create-home --home-dir /nonexistent \
                        --shell /bin/false --gid ae400agent ae400agent"

# Rebuild when the source in the AE400 tree changes.
do_compile[file-checksums] += " \
    ${AE400_CLOUD_AGENT}/go.mod:True \
    ${AE400_CLOUD_AGENT}/cmd:True \
    ${AE400_CLOUD_AGENT}/internal:True \
"
do_install[file-checksums] += "${AE400_CLOUD_AGENT}/init.d/cloud-agent:True"

do_configure[noexec] = "1"

do_compile() {
    if [ "${BUILD_ARCH}" != "x86_64" ]; then
        bbfatal "ae400-agent: the pinned Go toolchain is for an x86_64 build host (this one is ${BUILD_ARCH})"
    fi
    export PATH="${WORKDIR}/go/bin:${PATH}"
    export GOROOT="${WORKDIR}/go"
    export GOPATH="${WORKDIR}/gopath"
    export GOCACHE="${WORKDIR}/gocache"
    export GOTOOLCHAIN="local"
    export GOPROXY="off"
    export GOFLAGS="-modcacherw"
    export CGO_ENABLED="0"
    unset GOOS GOARCH

    mkdir -p ${B}
    cd ${AE400_CLOUD_AGENT}
    # -buildvcs=false: the source sits inside the AE400 git tree; the version
    # comes from the recipe, not from that repository's state.
    GOOS=linux GOARCH=arm64 go build -trimpath -buildvcs=false \
        -ldflags "-s -w -X main.version=${PV}" \
        -o ${B}/ae400-agent ./cmd/ae400-agent
}

do_install() {
    install -D -m 0755 ${B}/ae400-agent ${D}${bindir}/ae400-agent
    install -D -m 0755 ${AE400_CLOUD_AGENT}/init.d/cloud-agent ${D}${sysconfdir}/init.d/cloud-agent
}

# Note: do NOT inherit update-rc.d. /etc/init.d/ae400 starts the service
# script after the gateway (start_companions), at boot and after a bundle
# install, the same way as remote access and the MQTT bridge.

FILES:${PN} = " \
    ${bindir}/ae400-agent \
    ${sysconfdir}/init.d/cloud-agent \
"
RDEPENDS:${PN} = "ca-certificates"

# A static Go program, already stripped by the linker flags above.
INHIBIT_PACKAGE_STRIP = "1"
INHIBIT_PACKAGE_DEBUG_SPLIT = "1"
INHIBIT_SYSROOT_STRIP = "1"
INSANE_SKIP:${PN} += "already-stripped ldflags"

# Prevent RPM directory ownership conflicts with base-system packages
DIRFILES = ""

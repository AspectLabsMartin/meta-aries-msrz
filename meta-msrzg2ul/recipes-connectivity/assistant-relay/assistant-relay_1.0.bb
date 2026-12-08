SUMMARY = "AE400 AI Assistant relay"
PR = "r0"
DESCRIPTION = "Carries questions from the AE400 web server to an optional AI box on \
the site network and holds the streamed answer for the Assistant page, so the \
single-threaded web server never waits on the box (spec 030, \
applications/assistant-relay). It makes no connection until the Assistant is \
switched on in the settings."
HOMEPAGE = "https://www.aspectlabs.com.au/"
LICENSE = "CLOSED"

# Aspect Labs source kept in the AE400 tree (standard library only, no modules
# to fetch, so the build needs no network). It needs Go 1.24 or newer, which
# this Yocto release does not carry, so the build uses the same official Go
# toolchain for the build host as the tailscale and ae400-agent recipes,
# pinned by checksum.
GO_HOST_VERSION = "1.27.4"
SRC_URI = "https://dl.google.com/go/go${GO_HOST_VERSION}.linux-amd64.tar.gz;name=gohost"
SRC_URI[gohost.sha256sum] = "7226736c2339719cda28fbf3a54d71aa63bcefe376e98cef00034268dab24840"

AE400_ASSISTANT_RELAY = "${TOPDIR}/../applications/assistant-relay"
S = "${WORKDIR}"
B = "${WORKDIR}/build"

# No account of its own: the relay runs as ae400web, the web server's user
# (they share the state directory and the local socket). The service script
# switches to it.

# Rebuild when the source in the AE400 tree changes.
do_compile[file-checksums] += " \
    ${AE400_ASSISTANT_RELAY}/go.mod:True \
    ${AE400_ASSISTANT_RELAY}/cmd:True \
    ${AE400_ASSISTANT_RELAY}/internal:True \
"
do_install[file-checksums] += "${AE400_ASSISTANT_RELAY}/init.d/assistant-relay:True"

do_configure[noexec] = "1"

do_compile() {
    if [ "${BUILD_ARCH}" != "x86_64" ]; then
        bbfatal "assistant-relay: the pinned Go toolchain is for an x86_64 build host (this one is ${BUILD_ARCH})"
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
    cd ${AE400_ASSISTANT_RELAY}
    # -buildvcs=false: the source sits inside the AE400 git tree; the version
    # comes from the recipe, not from that repository's state.
    GOOS=linux GOARCH=arm64 go build -trimpath -buildvcs=false \
        -ldflags "-s -w -X main.version=${PV}" \
        -o ${B}/assistant-relay ./cmd/assistant-relay
}

do_install() {
    install -D -m 0755 ${B}/assistant-relay ${D}${bindir}/assistant-relay
    install -D -m 0755 ${AE400_ASSISTANT_RELAY}/init.d/assistant-relay ${D}${sysconfdir}/init.d/assistant-relay
}

# Note: do NOT inherit update-rc.d. /etc/init.d/ae400 starts the service
# script after the gateway (start_companions), at boot and after a bundle
# install, the same way as the MQTT bridge and the phone app connection.

FILES:${PN} = " \
    ${bindir}/assistant-relay \
    ${sysconfdir}/init.d/assistant-relay \
"

# A static Go program, already stripped by the linker flags above.
INHIBIT_PACKAGE_STRIP = "1"
INHIBIT_PACKAGE_DEBUG_SPLIT = "1"
INHIBIT_SYSROOT_STRIP = "1"
INSANE_SKIP:${PN} += "already-stripped ldflags"

# Prevent RPM directory ownership conflicts with base-system packages
DIRFILES = ""

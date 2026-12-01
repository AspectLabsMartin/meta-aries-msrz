SUMMARY = "Tailscale for AE400 remote access"
PR = "r0"
DESCRIPTION = "Tailscale built small from its source for the AE400: one program \
holding the daemon and the command line client, with the features an inverter \
does not use left out. It runs in userspace networking mode, so it needs no \
kernel module and changes no route or firewall rule. It stays down until remote \
access is switched on in the web pages (applications/remote-access)."
HOMEPAGE = "https://tailscale.com"
LICENSE = "BSD-3-Clause"
LIC_FILES_CHKSUM = "file://LICENSE;md5=cadeae10a8856ddfdb129866b75b33e3"

# Tailscale needs a newer Go than this Yocto release carries, so the build
# uses the official Go toolchain for the build host, pinned by checksum.
# Go fetches the module sources of the pinned release during do_compile and
# checks them against go.sum (network needed for the first build only: the
# result is kept in the sstate cache).
GO_HOST_VERSION = "1.27.4"
SRC_URI = " \
    git://github.com/tailscale/tailscale.git;protocol=https;nobranch=1;name=tailscale \
    https://dl.google.com/go/go${GO_HOST_VERSION}.linux-amd64.tar.gz;name=gohost \
"
# v1.104.7
SRCREV_tailscale = "cbc74fe48ef1b1649f69a4d9a602319427e25102"
SRCREV_FORMAT = "tailscale"
SRC_URI[gohost.sha256sum] = "7226736c2339719cda28fbf3a54d71aa63bcefe376e98cef00034268dab24840"

S = "${WORKDIR}/git"
B = "${WORKDIR}/build"

# The service script and the client wrapper live in the AE400 source tree.
AE400_REMOTE_ACCESS = "${TOPDIR}/../applications/remote-access"
do_install[file-checksums] += "${AE400_REMOTE_ACCESS}/tailscale:True ${AE400_REMOTE_ACCESS}/init.d/remote-access:True"

# What is kept on top of Tailscale's smallest build ("--min"):
#   netstack            userspace networking (no TUN device)
#   cli                 the command line client inside the daemon program
#   nattraversal, udptransport, portmapper
#                       direct connections through the site router
#   unixsocketidentity  only root may change the daemon; others read its state
#   health, ipnbus      state and sign-in link for the web pages
#   bakedroots          built-in CA roots as a fallback
#   cachenetmap         comes back up when Tailscale's servers cannot be reached
#   tailnetlock         works in a tailnet that uses Tailnet Lock
#   cliconndiag         clearer client error messages
TAILSCALE_FEATURES = "netstack,cli,nattraversal,udptransport,portmapper,unixsocketidentity,health,ipnbus,bakedroots,cachenetmap,tailnetlock,cliconndiag"

do_configure[noexec] = "1"

do_compile() {
    if [ "${BUILD_ARCH}" != "x86_64" ]; then
        bbfatal "tailscale: the pinned Go toolchain is for an x86_64 build host (this one is ${BUILD_ARCH})"
    fi
    export PATH="${WORKDIR}/go/bin:${PATH}"
    export GOROOT="${WORKDIR}/go"
    export GOPATH="${WORKDIR}/gopath"
    export GOCACHE="${WORKDIR}/gocache"
    export GOTOOLCHAIN="local"
    export GOFLAGS="-modcacherw"
    export CGO_ENABLED="0"
    unset GOOS GOARCH

    cd ${S}
    tags="$(go run ./cmd/featuretags --min --add=${TAILSCALE_FEATURES})"
    short_rev="$(echo ${SRCREV_tailscale} | cut -c1-9)"
    mkdir -p ${B}
    GOOS=linux GOARCH=arm64 go build -tags="${tags}" -trimpath \
        -ldflags "-s -w -X tailscale.com/version.longStamp=${PV}-t${short_rev} -X tailscale.com/version.shortStamp=${PV}" \
        -o ${B}/tailscaled ./cmd/tailscaled
}

do_install() {
    install -D -m 0755 ${B}/tailscaled ${D}${sbindir}/tailscaled
    install -D -m 0755 ${AE400_REMOTE_ACCESS}/tailscale ${D}${bindir}/tailscale
    install -D -m 0755 ${AE400_REMOTE_ACCESS}/init.d/remote-access ${D}${sysconfdir}/init.d/remote-access
}

# Note: do NOT inherit update-rc.d. /etc/init.d/ae400 starts the service
# script with the gateway (start_companions), at boot and after a bundle
# install, the same way as the MQTT bridge.

FILES:${PN} = " \
    ${sbindir}/tailscaled \
    ${bindir}/tailscale \
    ${sysconfdir}/init.d/remote-access \
"
RDEPENDS:${PN} = "ca-certificates"

# A static Go program, already stripped by the linker flags above.
INHIBIT_PACKAGE_STRIP = "1"
INHIBIT_PACKAGE_DEBUG_SPLIT = "1"
INHIBIT_SYSROOT_STRIP = "1"
INSANE_SKIP:${PN} += "already-stripped ldflags"

# Prevent RPM directory ownership conflicts with base-system packages
DIRFILES = ""

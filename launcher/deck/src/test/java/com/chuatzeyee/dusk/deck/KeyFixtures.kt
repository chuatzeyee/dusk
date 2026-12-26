package com.chuatzeyee.dusk.deck

/**
 * Throwaway keys made with ssh-keygen for these tests only. They were never put on any server and
 * protect nothing.
 */
internal object KeyFixtures {
    /** `ssh-keygen -t ed25519 -N ""`: the kind a setup file carries. */
    val ED25519 = """
-----BEGIN OPENSSH PRIVATE KEY-----
b3BlbnNzaC1rZXktdjEAAAAABG5vbmUAAAAEbm9uZQAAAAAAAAABAAAAMwAAAAtzc2gtZW
QyNTUxOQAAACDxMMDsle+N9YxMh5aL4K4F1hXEb+jc2GqTYpybd9cQmAAAAJA4w+6jOMPu
owAAAAtzc2gtZWQyNTUxOQAAACDxMMDsle+N9YxMh5aL4K4F1hXEb+jc2GqTYpybd9cQmA
AAAEDtpRgFJ84w9NGK6S7x1+TXpv9KS70WmpMJU7X15yskL/EwwOyV7431jEyHlovgrgXW
FcRv6NzYapNinJt31xCYAAAACWR1c2stdGVzdAECAwQ=
-----END OPENSSH PRIVATE KEY-----
""".trimStart()

    /** `ssh-keygen -t ed25519 -N testpass`: locked with a passphrase. */
    val ED25519_ENCRYPTED = """
-----BEGIN OPENSSH PRIVATE KEY-----
b3BlbnNzaC1rZXktdjEAAAAACmFlczI1Ni1jdHIAAAAGYmNyeXB0AAAAGAAAABASVcaC+F
Pb5xUbb/w0UuvBAAAAEAAAAAEAAAAzAAAAC3NzaC1lZDI1NTE5AAAAIMpYw7auRIY/Ky31
p55Ex+KUdiHH71xacBKMcDOq7RoRAAAAkMgGaUMlYMGQd4XLhh05xdRBwhtUHmigAo//5i
OKSGaZ5zeoXuoQwjz3uealzwzT1YnbU6T3SmBBXDu4YOX3qd+p7aPa7qrjII/m6fsww/iL
Xip0QTjCzDeATS/8d/JJT90L3DV34tL175bOOBazdrhdzh4cZeGriUnvTGFXwtPIZq6p3w
Tb9BnTZE79gdYgkQ==
-----END OPENSSH PRIVATE KEY-----
""".trimStart()

    /** `ssh-keygen -t rsa -b 2048 -N ""`: OpenSSH format, wrong kind. */
    val RSA = """
-----BEGIN OPENSSH PRIVATE KEY-----
b3BlbnNzaC1rZXktdjEAAAAABG5vbmUAAAAEbm9uZQAAAAAAAAABAAABFwAAAAdzc2gtcn
NhAAAAAwEAAQAAAQEAqpY4XR3zGvV+wUvvEXZ8KyCUlEgFKaicSmyFA2fPF6UvzzdMgpya
aWS9+Li2g8az7RjUJh+GxNw41Pj+VS9l8WrXeNKHrGiTB/iefRwH90f/8AEBPZwyg8W1Nx
O8/pdXuNphTESZX1sLXkeNWgO35awoq6hvzhxI8gfO9OQAWcyF5vbe7J474lFmKMLDA28l
OT49gnq63gARnIWFThWNFdue8k432RVptrnJHOEda+dXdW0geIAO18Ov74ZxqqBv79rcpF
M6d8ldm14kn9N2+bAkHuLYoZnbrvuIAezAPXmMai4y4eTz6NQty4cVsvAmtpfuuDx7TuOf
menUQ+oU+wAAA8DO0Yo3ztGKNwAAAAdzc2gtcnNhAAABAQCqljhdHfMa9X7BS+8RdnwrIJ
SUSAUpqJxKbIUDZ88XpS/PN0yCnJppZL34uLaDxrPtGNQmH4bE3DjU+P5VL2Xxatd40oes
aJMH+J59HAf3R//wAQE9nDKDxbU3E7z+l1e42mFMRJlfWwteR41aA7flrCirqG/OHEjyB8
705ABZzIXm9t7snjviUWYowsMDbyU5Pj2CerreABGchYVOFY0V257yTjfZFWm2uckc4R1r
51d1bSB4gA7Xw6/vhnGqoG/v2tykUzp3yV2bXiSf03b5sCQe4tihmduu+4gB7MA9eYxqLj
Lh5PPo1C3LhxWy8Ca2l+64PHtO45+Z6dRD6hT7AAAAAwEAAQAAAQAbMRQ4TkyGK5knmWxj
ouNqwdLCoDL9JPy6JaTo72SPfFar9+tLlp2hLIcrsntFc329eYu3rVF/koBsp77C4r9Omv
Kl4R6crj63B+Zw7ZryIUP8L0InXqf0C/vgP6viA/XeaCZs+zJc2i0XEN4d+cxtNo11GhsD
Bnc06BG775bZZAHR6tg2KjOH/hGGq8Tmd0779DasTD7rVuEpTbrqri6WIye9UbwixApni2
GvzHBHhRX1mGaPPRfMSXsYz54CfiOeMIIZPyW83Z3Pc2/eDdrd5ztztpHumnWOSowsyHGX
T4IhdTeL0aPDo5aDqPxz1VyvqPwmsHz3mzZx45RtS4UBAAAAgQCf3oMmYN9VdCGh2FeJfc
OD/Q1c/jQSkLaBK/BnsD/qyP7/U+jb+iPZLY/wY1RpcCFwZrvNtc0Ujm6SEWhcMpseZUj5
v/HOyzD/SvSuVpxhYruSOlwVhtRskMTSJpcjstGH2mfuWIhY1mWU4zpqVtQAj96uvzpXjf
jpiykCJMiU+AAAAIEA4cIQ/3qTQ3gLVe2dbILP0lF6a5LM7XVOKWr6m2FKQpgJAyYlSx7Y
TKkSYxz3Nl0UmbThKixdaNOAJYM9WxRjOjqQtJyBi8SyGR73qBvBGit1Eja6Om0sKtLGC8
0Rxz/t6f/OfnJihtBHGkmitjCHh8HqeXFmJTftDdbAhKZrsiEAAACBAMFwKY28ajS1xstF
X6vbc1/lGvZa6JG5Up4eB+LTHkBrjEfx1FQ55C3bnnsgiRaAXT4HjfvtGHH3Sys4bkzOd5
yXGIzicTimASWl9rFpPKcUTChpkCdoCyzW2Q4+FkAP6fYaNUT+AQPax9YhrgA+slIMjc0+
Kbp+iPaqPzYK89ubAAAACWR1c2stdGVzdAE=
-----END OPENSSH PRIVATE KEY-----
""".trimStart()

    /** The start of an old PEM format RSA key: enough to be recognised as the wrong kind. */
    const val RSA_PEM_HEAD = "-----BEGIN RSA PRIVATE KEY-----\nMIIEow\n-----END RSA PRIVATE KEY-----\n"

    /** A server's public host key line, as in /etc/ssh/ssh_host_ed25519_key.pub, and what `ssh-keygen -lf` prints for it. */
    const val HOST_KEY_LINE = "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAINPkt4QwFXf5VlHhUvallIPyMvkG8daasazDSfuK6PVM host"
    const val HOST_KEY_FINGERPRINT = "SHA256:bIm7c9ZaRs3CXZTiqFgbps/0ARJcn0g0tTNUOe3GIYw"

    /** The public half of [RSA], to stand in for an RSA host key line. */
    const val RSA_PUBLIC_LINE = "ssh-rsa AAAAB3NzaC1yc2EAAAADAQABAAABAQCqljhdHfMa9X7BS+8RdnwrIJSUSAUpqJxKbIUDZ88XpS/PN0yCnJppZL34uLaDxrPtGNQmH4bE3DjU+P5VL2Xxatd40oesaJMH+J59HAf3R//wAQE9nDKDxbU3E7z+l1e42mFMRJlfWwteR41aA7flrCirqG/OHEjyB8705ABZzIXm9t7snjviUWYowsMDbyU5Pj2CerreABGchYVOFY0V257yTjfZFWm2uckc4R1r51d1bSB4gA7Xw6/vhnGqoG/v2tykUzp3yV2bXiSf03b5sCQe4tihmduu+4gB7MA9eYxqLjLh5PPo1C3LhxWy8Ca2l+64PHtO45+Z6dRD6hT7 dusk-test"
}

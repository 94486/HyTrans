package com.hytrans.app;

import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;

/** 枚举本机可被局域网访问的 IPv4 私网地址（不依赖定位权限）。 */
public final class NetworkAddresses {
    private NetworkAddresses() {}

    public static class Addr {
        public final String iface;
        public final String label;
        public final String ip;
        public final int rank;

        Addr(String iface, String label, String ip, int rank) {
            this.iface = iface;
            this.label = label;
            this.ip = ip;
            this.rank = rank;
        }
    }

    public static List<Addr> list() {
        List<Addr> out = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> nis = NetworkInterface.getNetworkInterfaces();
            if (nis == null) return out;
            for (NetworkInterface ni : Collections.list(nis)) {
                try {
                    if (!ni.isUp() || ni.isLoopback()) continue;
                    String name = ni.getName() == null ? "" : ni.getName();
                    String lower = name.toLowerCase(Locale.ROOT);
                    if (lower.startsWith("rmnet") || lower.startsWith("ccmni") || lower.startsWith("tun")
                            || lower.startsWith("ppp") || lower.startsWith("docker") || lower.startsWith("dummy")) {
                        continue;
                    }
                    if (ni.isVirtual() && !lower.startsWith("ap") && !lower.startsWith("swlan")
                            && !lower.startsWith("rndis") && !lower.startsWith("usb")) {
                        continue;
                    }
                    for (InetAddress ia : Collections.list(ni.getInetAddresses())) {
                        if (!(ia instanceof Inet4Address)) continue;
                        if (ia.isLoopbackAddress() || ia.isLinkLocalAddress()) continue;
                        if (!ia.isSiteLocalAddress()) continue;
                        String ip = ia.getHostAddress();
                        if (!isPrivateV4(ip)) continue;
                        String label = labelFor(lower, name);
                        int rank = rankFor(lower);
                        out.add(new Addr(name, label, ip, rank));
                    }
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
        Collections.sort(out, new Comparator<Addr>() {
            @Override
            public int compare(Addr a, Addr b) {
                if (a.rank != b.rank) return a.rank - b.rank;
                int c = a.iface.compareTo(b.iface);
                return c != 0 ? c : a.ip.compareTo(b.ip);
            }
        });
        return out;
    }

    private static String labelFor(String lowerName, String raw) {
        if (lowerName.startsWith("wlan") || lowerName.startsWith("wifi") || lowerName.startsWith("wl")) return "Wi-Fi";
        if (lowerName.startsWith("ap") || lowerName.startsWith("swlan") || lowerName.startsWith("softap")) return "热点";
        if (lowerName.startsWith("rndis") || lowerName.startsWith("usb")) return "USB 网络共享";
        if (lowerName.startsWith("eth")) return "以太网";
        return raw;
    }

    private static int rankFor(String lowerName) {
        if (lowerName.startsWith("wlan") || lowerName.startsWith("wifi") || lowerName.startsWith("wl")) return 0;
        if (lowerName.startsWith("ap") || lowerName.startsWith("swlan") || lowerName.startsWith("softap")) return 1;
        if (lowerName.startsWith("rndis") || lowerName.startsWith("usb")) return 2;
        if (lowerName.startsWith("eth")) return 3;
        return 4;
    }

    private static boolean isPrivateV4(String ip) {
        String[] p = ip.split("\\.");
        if (p.length != 4) return false;
        try {
            int a = Integer.parseInt(p[0]);
            int b = Integer.parseInt(p[1]);
            if (a == 10) return true;
            if (a == 192 && b == 168) return true;
            if (a == 172 && b >= 16 && b <= 31) return true;
            return false;
        } catch (Exception e) {
            return false;
        }
    }
}

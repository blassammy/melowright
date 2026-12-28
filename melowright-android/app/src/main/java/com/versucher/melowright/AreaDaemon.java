package com.versucher.melowright;

import android.graphics.Point;
import android.graphics.Rect;
import android.os.Looper;
import android.view.Display;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

public class AreaDaemon {
    static final int PORT = 47811;
    static Class<?> orgClass, wctClass, tokenClass;
    static Object org;
    static final List<Object> tokens = new ArrayList<>();
    static final List<Object> leashes = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        ServerSocket server = new ServerSocket(PORT, 5, InetAddress.getByName("127.0.0.1"));
        server.setSoTimeout(500);
        Looper.prepareMainLooper();
        orgClass = Class.forName("android.window.DisplayAreaOrganizer");
        wctClass = Class.forName("android.window.WindowContainerTransaction");
        tokenClass = Class.forName("android.window.WindowContainerToken");
        Executor ex = Runnable::run;
        org = orgClass.getConstructor(Executor.class).newInstance(ex);
        int ime = orgClass.getField("FEATURE_IME_PLACEHOLDER").getInt(null);
        for (int f : new int[]{1, ime}) {
            List<?> list = (List<?>) orgClass.getMethod("registerOrganizer", int.class).invoke(org, f);
            for (Object item : list) {
                Object info = item.getClass().getMethod("getDisplayAreaInfo").invoke(item);
                if (info.getClass().getField("displayId").getInt(info) != 0) continue;
                tokens.add(info.getClass().getField("token").get(info));
                leashes.add(item.getClass().getMethod("getLeash").invoke(item));
            }
        }

        int height = 0;
        boolean top = false;
        boolean running = true;
        Rect last = null;
        while (running) {
            try (Socket s = server.accept()) {
                s.setSoTimeout(1000);
                String line = new BufferedReader(new InputStreamReader(s.getInputStream())).readLine();
                if (line != null) {
                    if (line.startsWith("SET ")) {
                        String[] a = line.trim().split(" ");
                        height = Math.max(0, Math.min(800, Integer.parseInt(a[1])));
                        top = a.length > 2 && a[2].equals("TOP");
                    } else if (line.equals("QUIT")) {
                        running = false;
                    }
                    s.getOutputStream().write(("OK " + height + "\n").getBytes());
                }
            } catch (SocketTimeoutException e) {
                // komut yok
            } catch (Exception e) {
                System.out.println("HATA " + e);
            }
            Point p = size();
            Rect want = (running && height > 0 && p.y > p.x) ? (top ? new Rect(0, height, p.x, p.y) : new Rect(0, 0, p.x, p.y - height)) : new Rect();
            if (!want.equals(last)) {
                apply(want);
                last = want;
            }
        }
        orgClass.getMethod("unregisterOrganizer").invoke(org);
        System.exit(0);
    }

    static Point size() throws Exception {
        Class<?> g = Class.forName("android.hardware.display.DisplayManagerGlobal");
        Object global = g.getMethod("getInstance").invoke(null);
        Display d = (Display) g.getMethod("getRealDisplay", int.class).invoke(global, 0);
        Point p = new Point();
        d.getRealSize(p);
        return p;
    }

    static void apply(Rect r) throws Exception {
        Object wct = wctClass.getConstructor().newInstance();
        for (Object token : tokens) {
            wctClass.getMethod("setBounds", tokenClass, Rect.class).invoke(wct, token, r);
        }
        orgClass.getMethod("applyTransaction", wctClass).invoke(org, wct);
        Class<?> sc = Class.forName("android.view.SurfaceControl");
        Class<?> tc = Class.forName("android.view.SurfaceControl$Transaction");
        Object tx = tc.getConstructor().newInstance();
        for (Object leash : leashes) {
            tc.getMethod("setPosition", sc, float.class, float.class).invoke(tx, leash, 0f, (float) r.top);
        }
        tc.getMethod("apply").invoke(tx);
    }
}

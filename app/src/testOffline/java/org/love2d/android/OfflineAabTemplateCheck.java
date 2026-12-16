package org.love2d.android;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FileInputStream;
import java.io.InputStream;
import java.io.OutputStream;

public final class OfflineAabTemplateCheck {
    public static void main(String[] args) throws Exception {
        try (OutputStream out = new FileOutputStream(args[2])) {
            try (InputStream in = new FileInputStream(args[1])) {
                System.out.println(OfflineAabTemplate.estimateRuntimeBytes(in));
            }
            OfflineAabTemplate.reconstruct(new File(args[0]), new File(args[1]), out);
        }
    }
}

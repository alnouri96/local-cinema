// Copyright 2023 Courville Software
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package com.archos.environment;

import java.io.Closeable;
import java.io.IOException;
import java.io.OutputStream;

public class ObservableOutputStream extends OutputStream implements Closeable {
    private final OutputStream outputStream;
    private Closeable onClose;

    public ObservableOutputStream(OutputStream outputStream) {
        this.outputStream = outputStream;
    }

    public void onClose(Closeable onClose) {
        this.onClose = onClose;
    }

    @Override
    public void write(int b) throws IOException {
        outputStream.write(b);
    }

    @Override
    public void write(byte[] bytes, int offset, int length) throws IOException {
        outputStream.write(bytes, offset, length);
    }

    @Override
    public void flush() throws IOException {
        outputStream.flush();
    }

    @Override
    public void close() throws IOException {
        // Close the SMB handle even if draining the stream fails.
        try (Closeable handle = onClose; OutputStream stream = outputStream) {
            // Resources close in reverse order.
        } catch (com.hierynomus.mssmb2.SMBApiException failure) {
            throw new IOException("Error closing SMB output stream", failure);
        }
    }
}

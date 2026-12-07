import react from '@vitejs/plugin-react';
import { defineConfig } from 'vitest/config';

export default defineConfig({
  plugins: [react()],
  server: {
    // dev only: the backend runs on :8080, so the browser never makes a cross-origin call
    proxy: { '/api': 'http://localhost:8080' },
  },
  test: {
    environment: 'jsdom',
    setupFiles: ['./src/test/setup.ts'],
    restoreMocks: true,
    unstubGlobals: true,
    // index.css is applied in the tests that import it (styles.test.ts checks what it styles)
    css: { include: [/index\.css$/] },
  },
});

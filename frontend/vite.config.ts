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
    // `npm run test:coverage`: lcov.info is read by SonarCloud (sonar-project.properties)
    coverage: {
      provider: 'v8',
      include: ['src/**/*.{ts,tsx}'],
      exclude: ['src/**/*.test.{ts,tsx}', 'src/test/**', 'src/main.tsx', 'src/vite-env.d.ts'],
      // paths relative to the repository root (frontend/src/...), where SonarCloud runs
      reporter: ['text-summary', ['lcov', { projectRoot: '..' }]],
    },
  },
});

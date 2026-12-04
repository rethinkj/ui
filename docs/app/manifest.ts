import type { MetadataRoute } from 'next';
import { appName } from '@/lib/shared';
import { defaultDescription } from '@/lib/seo';

export const dynamic = 'force-static';

export default function manifest(): MetadataRoute.Manifest {
  return {
    name: appName,
    short_name: appName,
    description: defaultDescription,
    start_url: '/',
    display: 'browser',
    background_color: '#0f1013',
    theme_color: '#2e62d9',
    icons: [{ src: '/logo.svg', sizes: 'any', type: 'image/svg+xml' }],
  };
}

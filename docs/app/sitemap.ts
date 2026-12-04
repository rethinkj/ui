import type { MetadataRoute } from 'next';
import { source } from '@/lib/source';
import { siteUrl } from '@/lib/shared';

export const dynamic = 'force-static';

/** Every page of the site, read from the docs at build time, so a new page is listed on its own. */
export default function sitemap(): MetadataRoute.Sitemap {
  // trailing slashes: GitHub Pages redirects /docs/x to /docs/x/
  const urls = ['/', ...source.getPages().map((page) => `${page.url.replace(/\/$/, '')}/`)];
  return urls.map((url) => ({ url: siteUrl + url }));
}

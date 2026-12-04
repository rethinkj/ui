import rawPageShots from '@/.generated/page-shots.json';
import { siteUrl } from './shared';

export interface OgImage {
  url: string;
  width: number;
  height: number;
  alt: string;
}

const pageShots = rawPageShots as unknown as Record<
  string,
  { url: string; width: number; height: number; alt?: string }
>;

export const defaultDescription =
  'A native, GPU-rendered desktop UI framework for Java 25 that draws everything itself and runs without a window for tests and AI agents.';

export const defaultOgImage: OgImage = {
  url: '/shots/examples/workbench-dark-2x.png',
  width: 1000,
  height: 600,
  alt: 'The Workbench example: a schema tree, a query editor and a result grid in cards, with a menu bar in its own title bar',
};

/** Normalizes a site path to match the static export's trailing-slash URLs. */
export function trailingSlashPath(url: string): string {
  return url === '/' ? '/' : `${url.replace(/\/$/, '')}/`;
}

/** Absolute canonical URL on ui.rethinkj.com with trailing slash. */
export function absoluteUrl(url: string): string {
  return `${siteUrl}${trailingSlashPath(url)}`;
}

/** First dark `<Shot>` on a docs page, or the Workbench hero shot if none is large enough for social cards. */
export function ogImageForPage(pageUrl: string, fallbackAlt: string): OgImage {
  const key = pageUrl.replace(/\/$/, '') || '/docs';
  const shot = pageShots[key];
  if (!shot || shot.width < 150 || shot.height < 100) return defaultOgImage;
  return {
    url: shot.url,
    width: shot.width,
    height: shot.height,
    alt: shot.alt ?? fallbackAlt,
  };
}

/** Serializes JSON-LD safely for embedding inside a `<script type="application/ld+json">` tag. */
export function jsonLdScript(data: Record<string, unknown>): string {
  return JSON.stringify(data).replace(/</g, '\\u003c');
}

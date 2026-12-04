import type { Metadata, Viewport } from 'next';
import { Provider } from '@/components/provider';
import { appName, repository, siteUrl } from '@/lib/shared';
import { defaultDescription, defaultOgImage } from '@/lib/seo';
import './global.css';

export const metadata: Metadata = {
  metadataBase: new URL(siteUrl),
  applicationName: appName,
  category: 'technology',
  title: { default: appName, template: `%s · ${appName}` },
  description: defaultDescription,
  authors: [{ name: 'rethinkj', url: repository }],
  creator: 'rethinkj',
  keywords: [
    'Java UI framework',
    'Java desktop GUI',
    'GPU-rendered UI',
    'Java 25',
    'wgpu',
    'SDL3',
    'headless UI testing',
    'rethinkj UI',
  ],
  robots: {
    index: true,
    follow: true,
    googleBot: {
      index: true,
      follow: true,
      'max-image-preview': 'large',
      'max-snippet': -1,
    },
  },
  icons: { icon: '/logo.svg' },
  openGraph: {
    type: 'website',
    siteName: appName,
    locale: 'en_US',
    url: `${siteUrl}/`,
    title: appName,
    description: defaultDescription,
    images: [defaultOgImage],
  },
  twitter: {
    card: 'summary_large_image',
    title: appName,
    description: defaultDescription,
    images: [defaultOgImage],
  },
};

export const viewport: Viewport = {
  themeColor: [
    { media: '(prefers-color-scheme: light)', color: '#ffffff' },
    { media: '(prefers-color-scheme: dark)', color: '#0f1013' },
  ],
};

export default function Layout({ children }: LayoutProps<'/'>) {
  return (
    <html lang="en" suppressHydrationWarning>
      <body className="flex flex-col min-h-screen">
        <Provider>{children}</Provider>
      </body>
    </html>
  );
}

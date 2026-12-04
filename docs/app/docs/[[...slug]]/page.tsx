import { source } from '@/lib/source';
import {
  DocsBody,
  DocsDescription,
  DocsPage,
  DocsTitle,
  MarkdownCopyButton,
  ViewOptionsPopover,
} from 'fumadocs-ui/layouts/docs/page';
import { notFound } from 'next/navigation';
import { getMDXComponents } from '@/components/mdx';
import type { Metadata } from 'next';
import { createRelativeLink } from 'fumadocs-ui/mdx';
import { appName, markdownUrl, repository, siteUrl } from '@/lib/shared';
import {
  absoluteUrl,
  defaultDescription,
  jsonLdScript,
  ogImageForPage,
  trailingSlashPath,
} from '@/lib/seo';

export default async function Page(props: PageProps<'/docs/[[...slug]]'>) {
  const params = await props.params;
  const page = source.getPage(params.slug);
  if (!page) notFound();

  const MDX = page.data.body;
  const markdown = markdownUrl(page);
  const url = absoluteUrl(page.url);
  const description = page.data.description ?? defaultDescription;
  const image = ogImageForPage(page.url, page.data.title);

  const breadcrumbs = [
    { name: appName, item: `${siteUrl}/` },
    { name: 'Docs', item: absoluteUrl('/docs') },
    ...page.slugs.flatMap((_, index) => {
      const crumb = source.getPage(page.slugs.slice(0, index + 1));
      return crumb ? [{ name: crumb.data.title, item: absoluteUrl(crumb.url) }] : [];
    }),
  ];

  const structuredData = {
    '@context': 'https://schema.org',
    '@graph': [
      {
        '@type': 'TechArticle',
        headline: page.data.title,
        description,
        url,
        image: `${siteUrl}${image.url}`,
        inLanguage: 'en',
        isPartOf: {
          '@type': 'WebSite',
          name: appName,
          url: `${siteUrl}/`,
        },
        author: {
          '@type': 'Organization',
          name: 'rethinkj',
          url: repository,
        },
      },
      {
        '@type': 'BreadcrumbList',
        itemListElement: breadcrumbs.map((crumb, index) => ({
          '@type': 'ListItem',
          position: index + 1,
          name: crumb.name,
          item: crumb.item,
        })),
      },
    ],
  };

  return (
    <DocsPage toc={page.data.toc} full={page.data.full}>
      <script
        type="application/ld+json"
        dangerouslySetInnerHTML={{ __html: jsonLdScript(structuredData) }}
      />
      <DocsTitle>{page.data.title}</DocsTitle>
      <DocsDescription className="mb-0">{page.data.description}</DocsDescription>
      <div className="flex flex-row gap-2 items-center border-b pb-6">
        <MarkdownCopyButton markdownUrl={markdown} />
        <ViewOptionsPopover
          markdownUrl={markdown}
          githubUrl={`${repository}/blob/main/docs/content/docs/${encodeURI(page.path)}`}
        />
      </div>
      <DocsBody>
        <MDX
          components={getMDXComponents({
            a: createRelativeLink(source, page),
          })}
        />
      </DocsBody>
    </DocsPage>
  );
}

export async function generateStaticParams() {
  return source.generateParams();
}

export async function generateMetadata(props: PageProps<'/docs/[[...slug]]'>): Promise<Metadata> {
  const params = await props.params;
  const page = source.getPage(params.slug);
  if (!page) notFound();

  const title = page.data.title;
  const socialTitle = `${title} · ${appName}`;
  const description = page.data.description ?? defaultDescription;
  const canonical = trailingSlashPath(page.url);
  const url = absoluteUrl(page.url);
  const image = ogImageForPage(page.url, title);

  return {
    title,
    description,
    alternates: {
      canonical,
      types: { 'text/markdown': markdownUrl(page) },
    },
    openGraph: {
      type: 'article',
      siteName: appName,
      locale: 'en_US',
      url,
      title: socialTitle,
      description,
      images: [image],
    },
    twitter: {
      card: 'summary_large_image',
      title: socialTitle,
      description,
      images: [image],
    },
  };
}

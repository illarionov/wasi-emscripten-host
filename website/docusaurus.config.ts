import {themes as prismThemes} from 'prism-react-renderer';
import type {Config} from '@docusaurus/types';
import type * as Preset from '@docusaurus/preset-classic';

const config: Config = {
  title: 'Wasi-emscripten-host',
  tagline: 'Dinosaurs are cool',
  favicon: 'img/favicon.ico',
  headTags: [
    {
      tagName: 'link',
      attributes: {rel: 'icon', type: 'image/svg+xml', sizes: 'any', href: '/img/favicon.svg'},
    },
  ],

  url: 'https://weh.released.at',
  baseUrl: '/',

  // GitHub pages deployment config.
  // If you aren't using GitHub pages, you don't need these.
  organizationName: 'illarionov', // Usually your GitHub org/user name.
  projectName: 'wasi-emscripten-host', // Usually your repo name.

  onBrokenLinks: 'throw',
  onBrokenMarkdownLinks: 'warn',

  i18n: {
    defaultLocale: 'en',
    locales: ['en'],
  },

  staticDirectories: ['static', process.env.API_REFERENCE_DIRECTORY ?? 'kdoc' ],

  presets: [
    [
      'classic',
      {
        blog: false,
        docs: {
          routeBasePath: '/',
          sidebarPath: './sidebars.ts',
          breadcrumbs: false,
          editUrl:
            'https://github.com/illarionov/wasi-emscripten-host/tree/main/website',
        },
        theme: {
          customCss: './src/css/custom.css',
        },
      } satisfies Preset.Options,
    ],
  ],

  themeConfig: {
    // Replace with your project's social card
    image: 'img/docusaurus-social-card.jpg',
    metadata: [{
      name: "keywords",
        content: "kotlin, wasm, emscripten, graalvm, graalwasm, chicory, endive, chasm"
      }],
    navbar: {
      title: 'WASI-Emscripten-Host',
      logo: {
        src: 'img/logo.svg',
      },
      items: [
        {
          type: 'docSidebar',
          sidebarId: 'tutorialSidebar',
          position: 'left',
          label: 'Documentation',
        },
        {
          href: "https://weh.released.at/api/index.html",
          label: 'API',
          position: 'left'
        },
        {
          href: 'https://github.com/illarionov/wasi-emscripten-host',
          label: 'GitHub',
          position: 'right',
        },
      ],
    },
    footer: {
      style: 'light',

      copyright: `Copyright © ${new Date().getFullYear()} Wasi-emscripten-host authors. Built with Docusaurus.`,
    },
    prism: {
      theme: {
        plain: {color: '#322f2c', backgroundColor: '#f8f7f4'},
        styles: [
          {types: ['comment', 'prolog', 'cdata'], style: {color: '#68645d'}},
          {types: ['keyword', 'tag', 'deleted'], style: {color: '#a82e14'}},
          {types: ['class-name', 'builtin', 'attr-name'], style: {color: '#80490c'}},
          {types: ['function', 'property', 'selector'], style: {color: '#195b87'}},
          {types: ['string', 'char', 'attr-value', 'inserted'], style: {color: '#226451'}},
          {types: ['number', 'constant', 'boolean'], style: {color: '#834976'}},
        ],
      },
      darkTheme: prismThemes.gruvboxMaterialDark,
      additionalLanguages: ['java', 'kotlin'],
    },
  } satisfies Preset.ThemeConfig,
};

export default config;

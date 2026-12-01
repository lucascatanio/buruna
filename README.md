<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/brand/buruna-wordmark-reversed.svg">
    <img src="docs/brand/buruna-wordmark.svg" alt="Burūna" width="320">
  </picture>
</p>

# Burūna

![CI](https://github.com/lucascatanio/buruna/actions/workflows/ci.yml/badge.svg?branch=dev)
![Deploy](https://github.com/lucascatanio/buruna/actions/workflows/deploy.yml/badge.svg?branch=main)
![Java](https://img.shields.io/badge/Java-21-blue)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.1.3-brightgreen)
![React](https://img.shields.io/badge/React-19-blue)
![TypeScript](https://img.shields.io/badge/TypeScript-5.9-blue)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-blue)
![License](https://img.shields.io/github/license/lucascatanio/buruna)

Biblioteca digital de mangás, manhwas e livros: capítulos por idioma, leitor de imagens
pensado para o celular em 4G, livros em PDF e EPUB, e obras importadas do MangaDex e de
outros sites (pelo manga-downloader, ainda sem tela), com as do MangaDex acompanhadas.

**[buruna.com.br](https://buruna.com.br)**

## Stack

Backend em Java 21 + Spring Boot 4.1.3, Clean Architecture por bounded context
(`identity`, `work`, `reading`, `engagement`, `sourcing`, `admin`), PostgreSQL + Flyway,
JWT + Refresh Token + 2FA (TOTP), arquivos no Google Cloud Storage via URLs
assinadas, extração de páginas (PDFBox, bsdtar) num Cloud Run Job. Frontend em React 19 +
TypeScript, Vite, shadcn/ui, Tailwind CSS, pdf.js e foliate-js. Deploy em Cloud Run (GCP). Detalhes completos: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).

## Destaques técnicos

* Monolito modular com Clean Architecture por bounded context.
* Domínio rico com DDD pragmático.
* Autenticação com JWT, refresh token e 2FA TOTP.
* Capítulo como unidade de leitura: upload em CBZ, CBR ou PDF, convertido em páginas num
  Cloud Run Job; leitor com página a página ou rolagem, versão leve e pré-carregamento.
* Livros em PDF (lido por trechos) e EPUB (foliate-js, com o conteúdo isolado por CSP).
* Import e sync do MangaDex: grupo preferido por idioma, avisos ao ADM e e-mail diário.
  Import de outros sites pelo manga-downloader, com metadados do AniList (por enquanto só
  pela API, sem tela).
* Arquivos no Google Cloud Storage, privados, acessados só por URLs assinadas.
* Migrations versionadas com Flyway.
* Testes automatizados com JUnit, Testcontainers e ArchUnit.
* CI com GitHub Actions.
* Deploy em Cloud Run na Google Cloud Platform.

## Quickstart local

```bash
cp .env.example .env            # e deixe a RESEND_API_KEY vazia (issue #169)
scripts/dev-env.sh up           # Postgres (5433), backend no profile local (8080) e Vite (5173)
scripts/dev-env.sh admin        # cria uma conta ADMIN e mostra o e-mail e a senha
```

O app abre em `http://localhost:5173`. `scripts/dev-env.sh down` derruba o que o `up`
subiu. Para subir cada parte à mão, as variáveis obrigatórias e as notas de setup:
[docs/DEVELOPMENT.md](docs/DEVELOPMENT.md).

## Documentação

| Documento                                              | Conteúdo                                                                        |
| ------------------------------------------------------ | ------------------------------------------------------------------------------- |
| [Constituição](.specify/memory/constitution.md)        | Regras do projeto: arquitetura, domínio, segurança, testes e fluxo              |
| [specs/](specs/)                                       | Specs, planos e tarefas de cada feature (Spec Kit)                              |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)           | Como o sistema está montado, fluxos de usuário e registro de decisões           |
| [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md)             | Setup local completo, variáveis obrigatórias e comandos                         |
| [docs/DATABASE.md](docs/DATABASE.md)                   | Modelo de dados, constraints, índices e migrations                              |
| [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md)               | Infraestrutura GCP, Cloud Run, GCE, GCS e Secret Manager                        |
| [docs/TESTING.md](docs/TESTING.md)                     | Pirâmide de testes, convenções e como rodar                                     |
| [SECURITY.md](SECURITY.md)                             | JWT/refresh, RBAC, rate limit, 2FA e reporte de vulnerabilidades                |
| [docs/glossario-dominio.md](docs/glossario-dominio.md) | Vocabulário de domínio                                                          |
| [docs/brand/BRAND.md](docs/brand/BRAND.md)             | Marca: logo, cores e regras de uso                                              |
| [CONTRIBUTING.md](CONTRIBUTING.md)                     | Fluxo de PR e como escrever uma spec                                            |

## Licença

Ver [LICENSE](LICENSE).

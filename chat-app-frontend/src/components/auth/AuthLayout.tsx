import React from "react";
import ChatBubbleOutlineIcon from "@mui/icons-material/ChatBubbleOutlineOutlined";

interface AuthLayoutProps {
  /** Headline of the brand panel. */
  brandTitle: string;
  /** Content under the brand headline. */
  brandContent: React.ReactNode;
  title: string;
  subtitle: string;
  /** Lines with links to the other pages, under the form. */
  footer: React.ReactNode;
  children: React.ReactNode;
}

/** Two columns: a brand panel and the form. */
function AuthLayout({ brandTitle, brandContent, title, subtitle, footer, children }: AuthLayoutProps) {
  return (
    // The page scrolls here because App.css hides overflow on the body.
    <div className="auth-layout-wrapper flex h-screen flex-wrap overflow-y-auto bg-surface text-text-primary">
      {/* In light themes the selection text color is the theme's darkest tone, so it fills the panel. */}
      <section className="flex min-h-full flex-[1_1_480px] flex-col gap-12 bg-on-selection px-16 py-14 text-avatar-ink dark:bg-selection-bg dark:text-on-selection">
        <div className="flex items-center gap-2.5 text-lg/normal font-bold">
          {/* TODO: replace when an icon library is chosen (record 61, phase 2). */}
          <ChatBubbleOutlineIcon aria-hidden="true" />
          Chat App
        </div>
        <div className="my-auto max-w-115 text-base/[1.6]">
          <h2 className="mb-5 text-[40px]/[1.15] font-bold tracking-[-0.02em]">{brandTitle}</h2>
          {brandContent}
        </div>
      </section>
      <main className="flex min-h-full flex-[1_1_480px] items-center justify-center px-6 py-12">
        <div className="w-full max-w-95">
          <h1 className="mb-1.5 text-[28px] font-bold tracking-[-0.01em]">{title}</h1>
          <p className="mb-8 text-[15px] text-text-muted">{subtitle}</p>
          {children}
          <div className="mt-6 flex flex-col gap-3 text-center text-sm/[17px] text-text-muted [&_a]:font-semibold [&_a]:text-link">
            {footer}
          </div>
        </div>
      </main>
    </div>
  );
}

export default AuthLayout;

import React from "react";
import { useTheme } from "@mui/material/styles";
import ChatBubbleOutlineIcon from "@mui/icons-material/ChatBubbleOutlineOutlined";
import "./AuthLayout.css";

interface AuthLayoutProps {
  /** Headline of the brand panel. */
  brandTitle: string;
  /** Content under the brand headline. */
  brandContent: React.ReactNode;
  title: string;
  subtitle: string;
  children: React.ReactNode;
}

/** Two columns: a brand panel and the form. */
function AuthLayout({ brandTitle, brandContent, title, subtitle, children }: AuthLayoutProps) {
  const { mode } = useTheme().palette;

  return (
    <div className="auth-layout-wrapper">
      <section className={`auth-layout-brand ${mode}`}>
        <div className="auth-layout-logo">
          <ChatBubbleOutlineIcon aria-hidden="true" />
          Chat App
        </div>
        <div className="auth-layout-brand-body">
          <h2>{brandTitle}</h2>
          {brandContent}
        </div>
      </section>
      <main className="auth-layout-main">
        <div className="auth-layout-form">
          <h1>{title}</h1>
          <p className="auth-layout-subtitle">{subtitle}</p>
          {children}
        </div>
      </main>
    </div>
  );
}

export default AuthLayout;

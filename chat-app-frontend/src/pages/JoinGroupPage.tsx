import React, { useEffect } from "react";
import { useParams } from "react-router-dom";
import { MessageSquareIcon } from "lucide-react";
import InvitePreviewCard from "../components/join/InvitePreviewCard";
import JoinTokenForm from "../components/join/JoinTokenForm";
import { ButtonLink } from "../components/ui/ButtonLink";
import { Card } from "../components/ui/Card";

interface JoinGroupPageProps {
  isAuthenticated: boolean;
}

function JoinGroupPage({ isAuthenticated }: JoinGroupPageProps) {
  const { token } = useParams<{ token?: string }>();

  useEffect(() => {
    document.title = "Join Group | Chat App";
  }, []);

  return (
    // The page scrolls here because App.css hides overflow on the body.
    <div className="join-group-page-wrapper flex h-screen flex-col overflow-y-auto bg-surface px-6 py-12 text-text-primary">
      <header className="mx-auto flex w-full max-w-300 items-center gap-2.5 text-lg/normal font-bold">
        <MessageSquareIcon className="text-link" />
        Chat App
      </header>
      <main className="m-auto w-full max-w-110 py-8">
        {token ? (
          <>
            <InvitePreviewCard key={token} token={token} isAuthenticated={isAuthenticated} />
            <details key={`${token}-form`} className="mt-6 text-sm/normal text-text-muted">
              <summary className="mb-2 cursor-pointer p-2 text-center">Have a token instead?</summary>
              <JoinTokenForm />
            </details>
          </>
        ) : (
          <Card>
            <h1 className="text-2xl/normal font-bold">Join a group</h1>
            <p className="text-[15px]/[1.55] text-text-secondary">
              Open the invite link you were sent, or paste its token here.
            </p>
            <JoinTokenForm />
            <ButtonLink to={isAuthenticated ? "/group/public" : "/login?redirect=%2Fjoin"} variant="text" fullWidth>
              {isAuthenticated ? "Back to chats" : "Go to sign in"}
            </ButtonLink>
          </Card>
        )}
      </main>
    </div>
  );
}

export default JoinGroupPage;

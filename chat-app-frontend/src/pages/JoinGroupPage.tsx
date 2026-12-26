import React, { useEffect } from "react";
import { Link as RouterLink, useParams } from "react-router-dom";
import { Button } from "@mui/material";
import ChatBubbleOutlineIcon from "@mui/icons-material/ChatBubbleOutlineOutlined";
import InvitePreviewCard from "../components/join/InvitePreviewCard";
import JoinTokenForm from "../components/join/JoinTokenForm";
import "./JoinGroupPage.css";

interface JoinGroupPageProps {
  isAuthenticated: boolean;
}

function JoinGroupPage({ isAuthenticated }: JoinGroupPageProps) {
  const { token } = useParams<{ token?: string }>();

  useEffect(() => {
    document.title = "Join Group | Chat App";
  }, []);

  return (
    <div className="join-group-page-wrapper">
      <header className="join-group-page-logo">
        <ChatBubbleOutlineIcon aria-hidden="true" />
        Chat App
      </header>
      <main>
        {token ? (
          <>
            <InvitePreviewCard key={token} token={token} isAuthenticated={isAuthenticated} />
            <details key={`${token}-form`}>
              <summary>Have a token instead?</summary>
              <JoinTokenForm />
            </details>
          </>
        ) : (
          <div className="join-card">
            <h1>Join a group</h1>
            <p className="invite-preview-description">Open the invite link you were sent, or paste its token here.</p>
            <JoinTokenForm />
            <Button
              component={RouterLink}
              to={isAuthenticated ? "/group/public" : "/login?redirect=%2Fjoin"}
              fullWidth
            >
              {isAuthenticated ? "Back to chats" : "Go to sign in"}
            </Button>
          </div>
        )}
      </main>
    </div>
  );
}

export default JoinGroupPage;

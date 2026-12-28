import React, { useState } from "react";
import { useNavigate } from "react-router-dom";
import { Button } from "../ui/Button";
import { TextField } from "../ui/TextField";

/** Opens the invite of a pasted join token. */
function JoinTokenForm() {
  const navigate = useNavigate();
  const [token, setToken] = useState("");

  const handleSubmit = (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    navigate(`/join/${encodeURIComponent(token.trim())}`);
  };

  return (
    <div className="join-token-form-wrapper">
      <form onSubmit={handleSubmit} className="flex gap-2">
        <div className="relative min-w-0 flex-1">
          <TextField
            label="Join token"
            isLabelHidden
            value={token}
            onChange={setToken}
            placeholder="Paste join token"
            autoComplete="off"
          />
        </div>
        <Button type="submit" disabled={!token.trim()}>
          Continue
        </Button>
      </form>
    </div>
  );
}

export default JoinTokenForm;

import React, { useState } from "react";
import { useNavigate } from "react-router-dom";
import { Button, OutlinedInput } from "@mui/material";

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
      <form onSubmit={handleSubmit}>
        <OutlinedInput
          value={token}
          onChange={(event) => setToken(event.target.value)}
          placeholder="Paste join token"
          inputProps={{ "aria-label": "Join token" }}
          autoComplete="off"
          fullWidth
          size="small"
        />
        <Button type="submit" variant="contained" disabled={!token.trim()}>
          Continue
        </Button>
      </form>
    </div>
  );
}

export default JoinTokenForm;

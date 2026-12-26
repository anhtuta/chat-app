import React, { useEffect, useState } from "react";
import { useNavigate, Link } from "react-router-dom";
import { Button, CircularProgress } from "@mui/material";
import AuthField from "../components/auth/AuthField";
import AuthLayout from "../components/auth/AuthLayout";
import { login } from "../services/api";
import { toUserErrorMessage } from "../utils/apiError";

interface LoginPageProps {
    onLoginSuccess: (username: string, fullname?: string | null) => void;
    redirectTo?: string | null;
}

function LoginPage({ onLoginSuccess, redirectTo = null }: LoginPageProps) {
    const navigate = useNavigate();
    const [username, setUsername] = useState("");
    const [password, setPassword] = useState("");
    const [error, setError] = useState<string | null>(null);
    const [loading, setLoading] = useState(false);

    useEffect(() => {
        document.title = "Sign in | Chat App";
    }, []);

    const handlePasswordChange = (value: string) => {
        setPassword(value);
        setError(null);
    };

    const handleSubmit = async (event: React.FormEvent<HTMLFormElement>) => {
        event.preventDefault();
        setError(null);
        setLoading(true);
        try {
            const result = await login(username.trim(), password);
            if ("success" in result && result.success) {
                onLoginSuccess(result.username ?? username.trim(), result.fullname ?? null);
                navigate(redirectTo || "/group/public", { replace: true });
            } else {
                setError(result.message || "Sign in failed");
            }
        } catch (err) {
            setError(toUserErrorMessage(err, "An error occurred. Please try again."));
        } finally {
            setLoading(false);
        }
    };

    return (
        <div className="login-page-wrapper">
            <AuthLayout
                brandTitle="Group conversations that stay in sync."
                brandContent={
                    <>
                        <p>
                            Messages, photos and video reach everyone in the group as they're sent, with roles that
                            decide who can moderate.
                        </p>
                        <div className="auth-layout-bubbles" aria-hidden="true">
                            <span>Release branch is cut. QA starts tomorrow.</span>
                            <span className="own">On it. I'll watch the media worker backlog.</span>
                        </div>
                    </>
                }
                title="Welcome back"
                subtitle="Sign in to continue to your chats."
            >
                <form onSubmit={handleSubmit}>
                    <div className="auth-layout-fields">
                        <AuthField
                            label="Username"
                            value={username}
                            onChange={setUsername}
                            autoComplete="username"
                        />
                        <AuthField
                            label="Password"
                            value={password}
                            onChange={handlePasswordChange}
                            autoComplete="current-password"
                            isPassword
                            hint={error ? { tone: "error", text: error } : null}
                        />
                    </div>
                    <Button
                        type="submit"
                        disabled={loading || !username.trim() || !password}
                        fullWidth
                        variant="contained"
                        size="large"
                    >
                        {loading ? <CircularProgress size={24} sx={{ color: "text.secondary" }} /> : "Sign in"}
                    </Button>
                </form>
                <p className="auth-layout-footer">
                    New here? <Link to="/register">Create an account</Link>
                </p>
                <p className="auth-layout-footer">
                    Have an invite? <Link to="/join">Open join link</Link>
                </p>
            </AuthLayout>
        </div>
    );
}

export default LoginPage;

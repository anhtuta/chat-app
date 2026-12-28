import React, { useEffect, useState } from "react";
import { useNavigate, Link } from "react-router-dom";
import AuthField from "../components/auth/AuthField";
import AuthLayout from "../components/auth/AuthLayout";
import { Button } from "../components/ui/Button";
import { Spinner } from "../components/ui/Spinner";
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
                        <div className="mt-10 flex flex-col gap-2.5 text-sm/normal" aria-hidden="true">
                            <span className="max-w-75 self-start rounded-[14px] rounded-bl-sm bg-current/12 px-3.5 py-2.5">
                                Release branch is cut. QA starts tomorrow.
                            </span>
                            <span className="max-w-75 self-end rounded-[14px] rounded-br-sm bg-selection-bg px-3.5 py-2.5 text-on-selection dark:bg-primary dark:text-on-primary">
                                On it. I'll watch the media worker backlog.
                            </span>
                        </div>
                    </>
                }
                title="Welcome back"
                subtitle="Sign in to continue to your chats."
                footer={
                    <>
                        <p>
                            New here? <Link to="/register">Create an account</Link>
                        </p>
                        <p>
                            Have an invite? <Link to="/join">Open join link</Link>
                        </p>
                    </>
                }
            >
                <form onSubmit={handleSubmit}>
                    <div className="mb-6 flex flex-col gap-4.5">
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
                        size="large"
                    >
                        {loading ? <Spinner /> : "Sign in"}
                    </Button>
                </form>
            </AuthLayout>
        </div>
    );
}

export default LoginPage;

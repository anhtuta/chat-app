import React, { useEffect, useState } from "react";
import { useNavigate, Link } from "react-router-dom";
import { Button, CircularProgress } from "@mui/material";
import AuthField, { type AuthFieldHint } from "../components/auth/AuthField";
import AuthLayout from "../components/auth/AuthLayout";
import { register } from "../services/api";
import { toUserErrorMessage } from "../utils/apiError";

const MIN_PASSWORD_LENGTH = 3;

function RegisterPage() {
    const navigate = useNavigate();
    const [username, setUsername] = useState("");
    const [password, setPassword] = useState("");
    const [confirmPassword, setConfirmPassword] = useState("");
    const [error, setError] = useState<string | null>(null);
    const [loading, setLoading] = useState(false);

    useEffect(() => {
        document.title = "Register | Chat App";
    }, []);

    const isPasswordLongEnough = password.length >= MIN_PASSWORD_LENGTH;
    const doPasswordsMatch = password === confirmPassword;
    let confirmHint: AuthFieldHint | null = null;
    if (confirmPassword) {
        confirmHint = doPasswordsMatch
            ? { tone: "success", text: "Passwords match." }
            : { tone: "error", text: "Passwords do not match." };
    }

    // The server's answer is about the username (taken or not allowed), so it shows there.
    const handleUsernameChange = (value: string) => {
        setUsername(value);
        setError(null);
    };

    const handleSubmit = async (event: React.FormEvent<HTMLFormElement>) => {
        event.preventDefault();
        setError(null);
        setLoading(true);
        try {
            const result = await register(username.trim(), password);
            if ("success" in result && result.success) {
                navigate("/login", { replace: true });
            } else {
                setError(result.message || "Registration failed");
            }
        } catch (err) {
            setError(toUserErrorMessage(err, "An error occurred. Please try again."));
        } finally {
            setLoading(false);
        }
    };

    return (
        <div className="register-page-wrapper">
            <AuthLayout
                brandTitle="Make an account in a minute."
                brandContent={
                    <ol>
                        <li>Pick a username people will find you by.</li>
                        <li>You land in Public Chat, with everyone.</li>
                        <li>Create a group, or join one from an invite link.</li>
                    </ol>
                }
                title="Create your account"
                subtitle="It's free, and it takes three fields."
            >
                <form onSubmit={handleSubmit}>
                    <div className="auth-layout-fields">
                        <AuthField
                            label="Username"
                            value={username}
                            onChange={handleUsernameChange}
                            autoComplete="username"
                            hint={error ? { tone: "error", text: error } : null}
                        />
                        <AuthField
                            label="Password"
                            value={password}
                            onChange={setPassword}
                            autoComplete="new-password"
                            isPassword
                            hint={
                                isPasswordLongEnough
                                    ? { tone: "success", text: "Looks good." }
                                    : { tone: "neutral", text: `At least ${MIN_PASSWORD_LENGTH} characters.` }
                            }
                        />
                        <AuthField
                            label="Confirm password"
                            value={confirmPassword}
                            onChange={setConfirmPassword}
                            autoComplete="new-password"
                            isPassword
                            hint={confirmHint}
                        />
                    </div>
                    <Button
                        type="submit"
                        disabled={loading || !username.trim() || !isPasswordLongEnough || !doPasswordsMatch}
                        fullWidth
                        variant="contained"
                        size="large"
                    >
                        {loading ? <CircularProgress size={24} sx={{ color: "text.secondary" }} /> : "Create account"}
                    </Button>
                </form>
                <p className="auth-layout-footer">
                    Already have an account? <Link to="/login">Sign in</Link>
                </p>
            </AuthLayout>
        </div>
    );
}

export default RegisterPage;

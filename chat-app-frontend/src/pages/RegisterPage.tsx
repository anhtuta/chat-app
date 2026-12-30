import React, { useEffect, useState } from "react";
import { useNavigate, Link } from "react-router-dom";
import AuthField from "../components/auth/AuthField";
import AuthLayout from "../components/auth/AuthLayout";
import { Button } from "../components/ui/Button";
import { Spinner } from "../components/ui/Spinner";
import type { TextFieldHint } from "../components/ui/TextField";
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
    let confirmHint: TextFieldHint | null = null;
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
                    <ol className="flex list-decimal flex-col gap-4.5 pl-[1.4em] marker:font-bold *:pl-2">
                        <li>Pick a username people will find you by.</li>
                        <li>You land in Public Chat, with everyone.</li>
                        <li>Create a group, or join one from an invite link.</li>
                    </ol>
                }
                title="Create your account"
                subtitle="It's free, and it takes three fields."
                footer={
                    <p>
                        Already have an account? <Link to="/login">Sign in</Link>
                    </p>
                }
            >
                <form onSubmit={handleSubmit}>
                    <div className="mb-6 flex flex-col gap-4.5">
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
                        size="large"
                    >
                        {loading ? <Spinner /> : "Create account"}
                    </Button>
                </form>
            </AuthLayout>
        </div>
    );
}

export default RegisterPage;

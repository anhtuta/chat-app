import React, { useEffect, useMemo, useState } from "react";
import { BrowserRouter, Routes, Route, Navigate, useNavigate, useLocation, useSearchParams } from "react-router-dom";
import { ThemeProvider, Box, CircularProgress } from "@mui/material";
import { checkAuth, logout as apiLogout } from "./services/api";
import ChatPage from "./pages/ChatPage";
import JoinGroupPage from "./pages/JoinGroupPage";
import LoginPage from "./pages/LoginPage";
import RegisterPage from "./pages/RegisterPage";
import { DEFAULT_THEME_ID, THEME_STORAGE_KEY, buildTheme, getThemePreset, themeOptions } from "./theme/tokens";
import { WebSocketProvider } from "./context/WebSocketProvider";
import { clearGroupMemberCounts } from "./hooks/useGroupMemberCount";
import { getSafeInternalPath } from "./utils/joinLinks";
import type { AuthState } from "./types/auth";
import type { ThemeId } from "./types/theme";
import "./App.css";

interface AppRoutesProps {
  selectedThemeId: ThemeId;
  onThemeChange: (themeId: ThemeId) => void;
}

interface RequireAuthProps {
  isAuth: boolean;
  children: React.ReactNode;
}

interface LoginRouteProps {
  isAuth: boolean;
  onLoginSuccess: (username: string, fullname?: string | null) => void;
}

function LoginRoute({ isAuth, onLoginSuccess }: LoginRouteProps) {
  const [searchParams] = useSearchParams();
  const redirectTo = getSafeInternalPath(searchParams.get("redirect"));

  if (isAuth) {
    return <Navigate to={redirectTo || "/group/public"} replace />;
  }

  return <LoginPage onLoginSuccess={onLoginSuccess} redirectTo={redirectTo} />;
}

/**
 * Sends signed-out visitors to the login page. Keep it at module scope: a component defined inside another one is a new
 * type on every render, so React would remount the whole chat (record 59).
 */
function RequireAuth({ isAuth, children }: RequireAuthProps) {
  const location = useLocation();
  if (!isAuth) {
    const redirect = `${location.pathname}${location.search}`;
    return <Navigate to={`/login?redirect=${encodeURIComponent(redirect)}`} replace />;
  }
  return <>{children}</>;
}

function AppRoutes({ selectedThemeId, onThemeChange }: AppRoutesProps) {
  const navigate = useNavigate();
  const [authState, setAuthState] = useState<AuthState>({
    checking: true,
    isAuth: false,
    username: null,
    fullname: null,
  });

  useEffect(() => {
    const fetchAuth = async () => {
      try {
        const data = await checkAuth();
        if (data.authenticated) {
          setAuthState({
            checking: false,
            isAuth: true,
            username: data.username,
            fullname: data.fullname ?? null,
          });
        } else {
          setAuthState({ checking: false, isAuth: false, username: null, fullname: null });
        }
      } catch (error) {
        console.error("Auth check failed:", error);
        setAuthState({ checking: false, isAuth: false, username: null, fullname: null });
      }
    };

    fetchAuth();
  }, []);

  const handleLoginSuccess = (username: string, fullname?: string | null) => {
    // On sign-in and not on logout: a request still running at logout could fill the cache again.
    clearGroupMemberCounts();
    setAuthState({
      checking: false,
      isAuth: true,
      username,
      fullname: fullname ?? null,
    });
  };

  const handleLogout = async () => {
    try {
      await apiLogout();
    } catch (error) {
      console.error("Logout failed:", error);
    } finally {
      setAuthState({ checking: false, isAuth: false, username: null, fullname: null });
      navigate("/login", { replace: true });
    }
  };

  if (authState.checking) {
    return (
      <Box
        sx={{
          display: "flex",
          justifyContent: "center",
          alignItems: "center",
          height: "100vh",
          background: "var(--color-surface)",
        }}
      >
        <CircularProgress />
      </Box>
    );
  }

  return (
    <WebSocketProvider username={authState.isAuth ? authState.username : null}>
      <Routes>
        <Route path="/" element={<Navigate to={authState.isAuth ? "/group/public" : "/login"} replace />} />
        <Route
          path="/login"
          element={<LoginRoute isAuth={authState.isAuth} onLoginSuccess={handleLoginSuccess} />}
        />
        <Route path="/register" element={authState.isAuth ? <Navigate to="/group/public" replace /> : <RegisterPage />} />
        <Route path="/join" element={<JoinGroupPage isAuthenticated={authState.isAuth} />} />
        <Route path="/join/:token" element={<JoinGroupPage isAuthenticated={authState.isAuth} />} />
        <Route
          path="/group"
          element={
            <RequireAuth isAuth={authState.isAuth}>
              <Navigate to="/group/public" replace />
            </RequireAuth>
          }
        />
        <Route
          path="/group/:groupId"
          element={
            <RequireAuth isAuth={authState.isAuth}>
              <ChatPage
                username={authState.username}
                fullname={authState.fullname}
                onLogout={handleLogout}
                selectedThemeId={selectedThemeId}
                onThemeChange={onThemeChange}
                themeOptions={themeOptions}
              />
            </RequireAuth>
          }
        />
        <Route path="*" element={<Navigate to="/" replace />} />
      </Routes>
    </WebSocketProvider>
  );
}

function App() {
  const [selectedThemeId, setSelectedThemeId] = useState<ThemeId>(
    () => getThemePreset(localStorage.getItem(THEME_STORAGE_KEY) ?? DEFAULT_THEME_ID).id,
  );

  const preset = useMemo(() => getThemePreset(selectedThemeId), [selectedThemeId]);
  const { cssVars, muiTheme } = useMemo(() => buildTheme(preset), [preset]);

  useEffect(() => {
    localStorage.setItem(THEME_STORAGE_KEY, preset.id);
  }, [preset]);

  useEffect(() => {
    const root = document.documentElement;
    Object.entries(cssVars).forEach(([name, value]) => {
      root.style.setProperty(name, value);
    });
    root.dataset.themeMode = preset.mode;
  }, [cssVars, preset]);

  return (
    <ThemeProvider theme={muiTheme}>
      <BrowserRouter>
        <AppRoutes selectedThemeId={preset.id} onThemeChange={setSelectedThemeId} />
      </BrowserRouter>
    </ThemeProvider>
  );
}

export default App;

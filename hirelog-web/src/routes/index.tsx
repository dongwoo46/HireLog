import { createBrowserRouter, Navigate } from "react-router-dom";
import { RootLayout } from "../layouts/RootLayout";
import MainPage from "../pages/MainPage";
import LoginPage from "../pages/LoginPage";
import SignupPage from "../pages/SignupPage";
import PasswordResetPage from "../pages/PasswordResetPage";
import RecoveryPage from "../pages/RecoveryPage";
import ServiceIntroPage from "../pages/ServiceIntroPage";
import JobRatingPage from "../pages/JobRatingPage";
import JobSummaryListPage from "../pages/JobSummaryListPage";
import JobSummaryDetailPage from "../pages/JobSummaryDetailPage";
import JobSummaryRequestPage from "../pages/JobSummaryRequestPage";
import UserRequestListPage from "../pages/UserRequestListPage";
import UserRequestDetailPage from "../pages/UserRequestDetailPage";
import UserRequestCreatePage from "../pages/UserRequestCreatePage";
import ProfilePage from "../pages/ProfilePage";
import JobSummaryArchivePage from "../pages/JobSummaryArchivePage";
import JdListPage from "../pages/JdListPage";
import BoardListPage from "../pages/BoardListPage";
import BoardDetailPage from "../pages/BoardDetailPage";
import AdminPage from "../pages/AdminPage";
import BoardPage from "../pages/BoardPage";
import CompanyListPage from "../pages/CompanyListPage";
import CompanyDetailPage from "../pages/CompanyDetailPage";
import { ProtectedRoute } from "../components/common/ProtectedRoute";
import { AdminRoute } from "../components/common/AdminRoute";
import { RouteErrorPage } from "../components/common/RouteErrorPage";

export const router = createBrowserRouter([
  {
    path: "/",
    element: <RootLayout />,
    errorElement: <RouteErrorPage />,
    children: [
      {
        index: true,
        element: <MainPage />,
      },
      {
        path: "login",
        element: <LoginPage />,
      },
      {
        path: "signup",
        element: <SignupPage />,
      },
      {
        path: "password-reset",
        element: <PasswordResetPage />,
      },
      {
        path: "recovery",
        element: <RecoveryPage />,
      },
      {
        path: "service-intro",
        element: <ServiceIntroPage />,
      },
      {
        path: "board",
        element: <BoardListPage />,
      },
      {
        path: "board/:id",
        element: <BoardDetailPage />,
      },
      {
        path: "boards",
        element: <BoardPage />,
      },

      // Protected Routes
      {
        element: <ProtectedRoute />,
        children: [
          {
            path: "jd",
            element: <JobSummaryListPage />,
          },
          {
            path: "jd/rate",
            element: <JobRatingPage />,
          },
          {
            path: "jd/:id",
            element: <JobSummaryDetailPage />,
          },
          {
            path: "jd/request",
            element: <JobSummaryRequestPage />,
          },
          {
            path: "companies",
            element: <CompanyListPage />,
          },
          {
            path: "companies/:id",
            element: <CompanyDetailPage />,
          },
          {
            path: "requests",
            element: <UserRequestListPage />,
          },
          {
            path: "requests/new",
            element: <UserRequestCreatePage />,
          },
          {
            path: "requests/:id",
            element: <UserRequestDetailPage />,
          },
          {
            path: "profile",
            element: <ProfilePage />,
          },
          {
            path: "archive",
            element: <JobSummaryArchivePage />,
          },
          {
            path: "my-jobs",
            element: <JobSummaryArchivePage />,
          },
          {
            path: "history",
            element: <JdListPage />,
          },

          {
            element: <AdminRoute />,
            children: [
              {
                path: "admin",
                element: <AdminPage />,
              },
              {
                path: "admin/jd/request",
                element: <Navigate to="/jd/request" replace />,
              },
            ],
          },
        ],
      },
    ],
  },
]);

/** @type {import('next').NextConfig} */
const isProd = process.env.NODE_ENV === "production";

const nextConfig = {
  output: "export",
  basePath: isProd ? "/mi-sports" : "", // served from mi-app-hub.github.io/mi-sports
  trailingSlash: true,
  images: {
    unoptimized: true,
  },
};

export default nextConfig;

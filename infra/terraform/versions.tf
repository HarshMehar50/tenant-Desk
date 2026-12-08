terraform {
  required_version = ">= 1.9"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 6.0"
    }
  }

  # TODO: create the S3 bucket first, then uncomment
  # backend "s3" {
  #   bucket       = "tenantdesk-tfstate"
  #   key          = "tenantdesk/terraform.tfstate"
  #   region       = "ap-south-1"
  #   use_lockfile = true
  # }
}

provider "aws" {
  region = var.region

  default_tags {
    tags = {
      Project     = "tenantdesk"
      Environment = var.environment
      ManagedBy   = "terraform"
    }
  }
}

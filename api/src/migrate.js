import 'dotenv/config';
import {readFile} from 'node:fs/promises';
import pg from 'pg';

const {Pool}=pg;
if(!process.env.DATABASE_URL) throw new Error('DATABASE_URL is required');

const pool=new Pool({
  connectionString:process.env.DATABASE_URL,
  ssl:process.env.DATABASE_SSL==='true'?{rejectUnauthorized:true}:undefined,
  max:2,
  connectionTimeoutMillis:10000
});

try {
  const schema=await readFile(new URL('../sql/schema.sql',import.meta.url),'utf8');
  await pool.query(schema);
  console.log('Database schema is up to date.');
} finally {
  await pool.end();
}

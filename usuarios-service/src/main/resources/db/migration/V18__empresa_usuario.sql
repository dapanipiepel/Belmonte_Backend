ALTER TABLE usuarios ADD empresa_id NUMBER(19);

ALTER TABLE usuarios ADD CONSTRAINT fk_usuarios_empresa
    FOREIGN KEY (empresa_id) REFERENCES empresas (id_empresa);

CREATE INDEX idx_usuarios_empresa ON usuarios (empresa_id);
